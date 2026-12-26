#!/usr/bin/env python3
"""
Tests de bout en bout (E2E), contrôle d'équivalence indépendant avec ai-inference / PeMSD7_V_228.csv,
et benchmark de latence / précision pour traffic-forecast-service.
"""

import argparse
import csv
from datetime import datetime, timedelta, timezone
import json
import math
from pathlib import Path
import sys
from typing import Any, Optional, Tuple
import urllib.error
import urllib.request

import numpy as np


BASE_EPOCH_UTC = datetime(2012, 5, 1, 0, 0, 0, tzinfo=timezone.utc)
STEP_MINUTES = 5
FIRST_TEST_INDEX = 10771
E_INDEX = FIRST_TEST_INDEX + 47  # 10818


def load_speeds_csv(csv_path: Path) -> np.ndarray:
    rows: list[list[float]] = []
    with csv_path.open("r", encoding="utf-8") as f:
        reader = csv.reader(f)
        for idx, raw_row in enumerate(reader):
            tokens = [tok.strip() for tok in raw_row if tok.strip() != ""]
            if not tokens:
                continue
            if idx == 0:
                try:
                    rows.append([float(tok) for tok in tokens])
                except ValueError:
                    continue
            else:
                rows.append([float(tok) for tok in tokens])
    return np.asarray(rows, dtype=np.float64)


def ts_at_index(idx: int) -> str:
    dt = BASE_EPOCH_UTC + timedelta(minutes=STEP_MINUTES * idx)
    return dt.strftime("%Y-%m-%dT%H:%M:%SZ")


def http_json(base_url: str, method: str, path: str, payload: Optional[dict] = None, timeout: float = 30.0) -> Tuple[int, Any, str]:
    url = f"{base_url.rstrip('/')}{path}"
    data = None
    headers = {"Accept": "application/json"}
    if payload is not None:
        data = json.dumps(payload).encode("utf-8")
        headers["Content-Type"] = "application/json"

    req = urllib.request.Request(url, data=data, headers=headers, method=method)
    try:
        with urllib.request.urlopen(req, timeout=timeout) as resp:
            raw = resp.read().decode("utf-8", errors="replace")
            status = resp.status
    except urllib.error.HTTPError as exc:
        raw = exc.read().decode("utf-8", errors="replace")
        status = exc.code

    try:
        parsed = json.loads(raw)
    except json.JSONDecodeError:
        parsed = None
    return status, parsed, raw


def main() -> int:
    parser = argparse.ArgumentParser(description="E2E & benchmark suite for traffic-forecast-service.")
    parser.add_argument("--api", default="http://traffic-forecast-service:8083")
    parser.add_argument("--ai", default="http://ai-inference:8000")
    parser.add_argument("--csv", default="data/PeMSD7_V_228.csv")
    parser.add_argument("--meta", default="ai-inference/models/meta.json")
    parser.add_argument("--bench", type=int, default=0)
    args = parser.parse_args()

    csv_path = Path(args.csv)
    meta_path = Path(args.meta)
    speeds_228 = load_speeds_csv(csv_path)
    meta = json.loads(meta_path.read_text(encoding="utf-8"))
    sensor_indices: list[int] = [int(i) for i in meta["sensor_indices_pems228"]]
    speeds_50 = speeds_228[:, sensor_indices]

    results: list[Tuple[str, bool, str]] = []

    def record(name: str, passed: bool, detail: str) -> None:
        results.append((name, passed, detail))
        print(f"[{'PASS' if passed else 'FAIL'}] {name} — {detail}")

    ref_iso = ts_at_index(E_INDEX)
    expected_targets = [ts_at_index(E_INDEX + k) for k in (1, 2, 3)]
    print(f"E = {E_INDEX} -> referenceTime = {ref_iso} | targets = {expected_targets}")

    # Direct AI calls on CSV rows [E-47..E] for independent equivalence verification
    csv_window_48x50 = speeds_50[E_INDEX - 47 : E_INDEX + 1, :].tolist()
    direct_ai_preds: dict[str, np.ndarray] = {}
    for model_name in ("LSTM", "GCN_LSTM"):
        st_ai, body_ai, raw_ai = http_json(
            args.ai,
            "POST",
            "/predict",
            {"model": model_name, "window": csv_window_48x50},
        )
        if st_ai != 200 or not isinstance(body_ai, dict):
            record(f"Direct AI /predict ({model_name})", False, f"HTTP {st_ai}: {raw_ai}")
            return 1
        direct_ai_preds[model_name] = np.asarray(body_ai["predictions"], dtype=np.float64)

    # 1, 2 & 3. Predictions, AI equivalence, and Comparison for sensorId in {1, 25} x {LSTM, GCN_LSTM}
    global_max_ai_diff = 0.0
    for sensor_id in (1, 25):
        col_idx = sensor_id - 1
        for model_name in ("LSTM", "GCN_LSTM"):
            st_p, body_p, raw_p = http_json(
                args.api,
                "POST",
                "/api/predictions",
                {"sensorId": sensor_id, "modelType": model_name, "referenceTime": ref_iso},
            )
            if st_p != 201 or not isinstance(body_p, dict):
                record(f"POST /api/predictions (s={sensor_id}, {model_name})", False, f"HTTP {st_p}: {raw_p}")
                continue

            pred_id = body_p.get("id")
            vals = body_p.get("values", [])
            targets_got = [v.get("targetTime") for v in vals]
            speeds_got = np.asarray([float(v["speed"]) for v in vals], dtype=np.float64)
            lat_ms = float(body_p.get("latencyMs", -1.0))
            ver = body_p.get("modelVersion", "")

            ok_pred = (
                len(vals) == 3
                and targets_got == expected_targets
                and lat_ms > 0.0
                and isinstance(ver, str)
                and len(ver) > 0
                and body_p.get("horizonMinutes") == 15
                and body_p.get("status") == "SUCCESS"
            )
            record(
                f"POST /api/predictions (s={sensor_id}, {model_name})",
                ok_pred,
                f"HTTP {st_p}, id={pred_id}, version={ver}, latencyMs={lat_ms:.2f} ms",
            )

            # 2. Independent equivalence vs direct ai-inference on CSV slice
            expected_ai_col = direct_ai_preds[model_name][:, col_idx]
            max_ai_diff = float(np.max(np.abs(speeds_got - expected_ai_col)))
            global_max_ai_diff = max(global_max_ai_diff, max_ai_diff)
            record(
                f"Equivalence Spring vs AI direct (s={sensor_id}, {model_name})",
                max_ai_diff <= 1e-3,
                f"max_diff={max_ai_diff:.6e} (tol=1e-3)",
            )

            # 3. Comparison vs CSV rows E+1, E+2, E+3 & idempotence on 2nd call
            st_c1, body_c1, raw_c1 = http_json(args.api, "GET", f"/api/predictions/{pred_id}/comparison")
            st_c2, body_c2, raw_c2 = http_json(args.api, "GET", f"/api/predictions/{pred_id}/comparison")
            if st_c1 == 200 and st_c2 == 200 and isinstance(body_c1, dict) and isinstance(body_c2, dict):
                pts = body_c1.get("points", [])
                obs_api = np.asarray([float(pt["observed"]) for pt in pts], dtype=np.float64)
                pred_api = np.asarray([float(pt["predicted"]) for pt in pts], dtype=np.float64)
                obs_csv = speeds_50[E_INDEX + 1 : E_INDEX + 4, col_idx]

                obs_diff = float(np.max(np.abs(obs_api - obs_csv)))
                err = pred_api - obs_csv
                expected_mae = float(np.mean(np.abs(err)))
                expected_rmse = float(math.sqrt(float(np.mean(err ** 2))))

                mae_diff = abs(float(body_c1["mae"]) - expected_mae)
                rmse_diff = abs(float(body_c1["rmse"]) - expected_rmse)
                same_computed_at = body_c1.get("computedAt") == body_c2.get("computedAt")

                ok_cmp = (
                    len(pts) == 3
                    and obs_diff <= 1e-9
                    and mae_diff <= 1e-9
                    and rmse_diff <= 1e-9
                    and same_computed_at
                )
                record(
                    f"Comparison & idempotence (s={sensor_id}, {model_name})",
                    ok_cmp,
                    f"MAE={body_c1['mae']:.4f}, RMSE={body_c1['rmse']:.4f}, obs_diff={obs_diff:.2e}, sameComputedAt={same_computed_at}",
                )
            else:
                record(
                    f"Comparison & idempotence (s={sensor_id}, {model_name})",
                    False,
                    f"HTTP {st_c1}/{st_c2}: {raw_c1} / {raw_c2}",
                )

    print(f"\n>>> Écart maximal global Spring vs ai-inference direct : {global_max_ai_diff:.6e}")

    # 4. Error cases
    st_w, body_w, _ = http_json(
        args.api,
        "POST",
        "/api/predictions",
        {"sensorId": 1, "modelType": "GCN_LSTM", "referenceTime": "2012-05-01T00:00:00Z"},
    )
    record(
        "Error 409 WINDOW_INCOMPLETE (start of series)",
        st_w == 409 and isinstance(body_w, dict) and body_w.get("code") == "WINDOW_INCOMPLETE",
        f"HTTP {st_w}, code={body_w.get('code') if isinstance(body_w, dict) else body_w}",
    )

    st_s, body_s, _ = http_json(
        args.api,
        "POST",
        "/api/predictions",
        {"sensorId": 9999, "modelType": "GCN_LSTM", "referenceTime": ref_iso},
    )
    record(
        "Error 404 SENSOR_NOT_FOUND (sensorId=9999)",
        st_s == 404 and isinstance(body_s, dict) and body_s.get("code") == "SENSOR_NOT_FOUND",
        f"HTTP {st_s}, code={body_s.get('code') if isinstance(body_s, dict) else body_s}",
    )

    st_last, body_last, _ = http_json(
        args.api,
        "POST",
        "/api/predictions",
        {"sensorId": 1, "modelType": "GCN_LSTM", "referenceTime": "2012-06-13T23:55:00Z"},
    )
    if st_last == 201 and isinstance(body_last, dict):
        last_id = body_last["id"]
        st_cm, body_cm, _ = http_json(args.api, "GET", f"/api/predictions/{last_id}/comparison")
        record(
            "Last timestamp 201 then comparison 409 OBSERVATIONS_MISSING",
            st_cm == 409 and isinstance(body_cm, dict) and body_cm.get("code") == "OBSERVATIONS_MISSING",
            f"POST={st_last} (id={last_id}), comparison={st_cm} code={body_cm.get('code') if isinstance(body_cm, dict) else body_cm}",
        )
    else:
        record("Last timestamp 201 then comparison 409 OBSERVATIONS_MISSING", False, f"POST HTTP {st_last}")

    st_bad_ref, body_bad_ref, _ = http_json(
        args.api,
        "POST",
        "/api/predictions",
        {"sensorId": 1, "modelType": "LSTM", "referenceTime": "2012-06-07T13:32:00Z"},
    )
    record(
        "Error 400 INVALID_REFERENCE_TIME (unaligned)",
        st_bad_ref == 400 and isinstance(body_bad_ref, dict) and body_bad_ref.get("code") == "INVALID_REFERENCE_TIME",
        f"HTTP {st_bad_ref}, code={body_bad_ref.get('code') if isinstance(body_bad_ref, dict) else body_bad_ref}",
    )

    # 5. Optional Benchmark (--bench N)
    if args.bench > 0:
        print(f"\n--- Benchmark ({args.bench} prévisions par modèle sur sensorId=1, pas de 20 indices) ---")
        for model_name in ("GCN_LSTM", "LSTM"):
            lat_list: list[float] = []
            tot_list: list[float] = []
            mae_list: list[float] = []
            rmse_list: list[float] = []
            bench_ok = True

            for i in range(args.bench):
                step_idx = E_INDEX + 20 * i
                ref_t = ts_at_index(step_idx)
                st_b, body_b, raw_b = http_json(
                    args.api,
                    "POST",
                    "/api/predictions",
                    {"sensorId": 1, "modelType": model_name, "referenceTime": ref_t},
                )
                if st_b != 201 or not isinstance(body_b, dict):
                    bench_ok = False
                    print(f"  ERREUR bench {model_name} i={i}: HTTP {st_b} {raw_b}")
                    break
                lat_list.append(float(body_b["latencyMs"]))
                tot_list.append(float(body_b["totalLatencyMs"]))

                st_cb, body_cb, _ = http_json(args.api, "GET", f"/api/predictions/{body_b['id']}/comparison")
                if st_cb == 200 and isinstance(body_cb, dict):
                    mae_list.append(float(body_cb["mae"]))
                    rmse_list.append(float(body_cb["rmse"]))
                else:
                    bench_ok = False
                    break

            if bench_ok and lat_list:
                lat_arr = np.asarray(lat_list)
                tot_arr = np.asarray(tot_list)
                summary = (
                    f"latencyMs[mean={np.mean(lat_arr):.2f}, med={np.median(lat_arr):.2f}, p95={np.percentile(lat_arr, 95):.2f}] | "
                    f"totalLatencyMs[mean={np.mean(tot_arr):.2f}, med={np.median(tot_arr):.2f}, p95={np.percentile(tot_arr, 95):.2f}] | "
                    f"MAE_mean={np.mean(mae_list):.4f}, RMSE_mean={np.mean(rmse_list):.4f}"
                )
                record(f"Benchmark {args.bench}x {model_name}", True, summary)
            else:
                record(f"Benchmark {args.bench}x {model_name}", False, "Benchmark interrupted")

    # Summary Table
    print("\n" + "=" * 105)
    print(f"{'TEST CASE':<56} | {'STATUS':<6} | {'DETAILS'}")
    print("-" * 105)
    for name, passed, detail in results:
        print(f"{name:<56} | {'PASS' if passed else 'FAIL':<6} | {detail}")
    print("=" * 105)
    failed = sum(1 for _, ok, _ in results if not ok)
    print(f"TOTAL : {len(results) - failed}/{len(results)} PASS")
    return 0 if failed == 0 else 1


if __name__ == "__main__":
    sys.exit(main())
