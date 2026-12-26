#!/usr/bin/env python3
"""
Vérification de cohérence de GET /api/observations/window sur la première fenêtre de test PeMSD7.

Dans UrbanFlow_Smart_Colab_GPU executer.ipynb (cellule 8) :
  T = 12672, TRAIN_FRAC = 0.70, VAL_FRAC = 0.15
  n_val = int(12672 * (0.70 + 0.15)) = 10771  (premier indice de test en base 0)
  E = 10771 + 47 = 10818  -> fenêtre de 48 pas couvrant les lignes 10771..10818 incluses.
"""

import argparse
import csv
from datetime import datetime, timedelta, timezone
import json
from pathlib import Path
import sys
import urllib.error
import urllib.parse
import urllib.request

import numpy as np


BASE_EPOCH_UTC = datetime(2012, 5, 1, 0, 0, 0, tzinfo=timezone.utc)
STEP_MINUTES = 5
FIRST_TEST_INDEX = 10771
WINDOW_SIZE = 48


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


def parse_iso_utc(ts_str: str) -> datetime:
    if ts_str.endswith("Z"):
        ts_str = ts_str[:-1] + "+00:00"
    return datetime.fromisoformat(ts_str).astimezone(timezone.utc)


def main() -> int:
    parser = argparse.ArgumentParser(description="Vérifie GET /api/observations/window face à PeMSD7_V_228.csv.")
    parser.add_argument(
        "--api",
        default="http://traffic-data-service:8082",
        help="URL de traffic-data-service (défaut: http://traffic-data-service:8082)",
    )
    args = parser.parse_args()

    repo_root = Path(__file__).resolve().parent.parent
    v_csv_path = repo_root / "data" / "PeMSD7_V_228.csv"
    meta_path = repo_root / "ai-inference" / "models" / "meta.json"

    speeds_228 = load_speeds_csv(v_csv_path)
    meta = json.loads(meta_path.read_text(encoding="utf-8"))
    sensor_indices: list[int] = [int(i) for i in meta["sensor_indices_pems228"]]

    end_index = FIRST_TEST_INDEX + (WINDOW_SIZE - 1)  # 10771 + 47 = 10818
    start_index = end_index - (WINDOW_SIZE - 1)       # 10771
    end_dt = BASE_EPOCH_UTC + timedelta(minutes=STEP_MINUTES * end_index)
    end_iso = end_dt.strftime("%Y-%m-%dT%H:%M:%SZ")

    query = urllib.parse.urlencode({"size": WINDOW_SIZE, "end": end_iso})
    url = f"{args.api.rstrip('/')}/api/observations/window?{query}"
    print(f"Appel GET {url}")
    print(f"Comparaison avec PeMSD7_V_228.csv lignes [{start_index}..{end_index}] (E={end_index}, base 0)")

    req = urllib.request.Request(url, headers={"Accept": "application/json"}, method="GET")
    try:
        with urllib.request.urlopen(req, timeout=30.0) as resp:
            status = resp.status
            body = json.loads(resp.read().decode("utf-8"))
    except urllib.error.HTTPError as exc:
        print(f"ERREUR HTTP {exc.code} : {exc.read().decode('utf-8', errors='replace')}", file=sys.stderr)
        return 1

    sensor_ids = [int(x) for x in body.get("sensorIds", [])]
    expected_sensor_ids = list(range(1, 51))
    sensors_ok = sensor_ids == expected_sensor_ids

    timestamps_raw = body.get("timestamps", [])
    timestamps_dt = [parse_iso_utc(ts) for ts in timestamps_raw]
    expected_step = timedelta(minutes=STEP_MINUTES)
    timestamps_ok = (
        len(timestamps_dt) == WINDOW_SIZE
        and timestamps_dt[-1] == end_dt
        and all(timestamps_dt[i + 1] - timestamps_dt[i] == expected_step for i in range(WINDOW_SIZE - 1))
    )

    received_matrix = np.asarray(body.get("values", []), dtype=np.float64)
    expected_matrix = speeds_228[start_index : end_index + 1, sensor_indices]

    if received_matrix.shape != expected_matrix.shape:
        print(
            f"ERREUR de forme : reçu {received_matrix.shape}, attendu {expected_matrix.shape}",
            file=sys.stderr,
        )
        return 1

    max_diff = float(np.max(np.abs(received_matrix - expected_matrix)))
    matrix_ok = max_diff <= 1e-9

    print(f"  - HTTP status               : {status}")
    print(f"  - Forme values              : {received_matrix.shape} (attendu : (48, 50))")
    print(f"  - sensorIds == 1..50        : {sensors_ok} ({sensor_ids[:3]}..{sensor_ids[-3:]})")
    print(f"  - timestamps 48 pas x 5 min : {timestamps_ok} ({timestamps_raw[0]} -> {timestamps_raw[-1]})")
    print(f"  - Écart maximal |API - CSV| : {max_diff:.6e} (tolérance : 1.0e-9)")

    passed = (status == 200) and sensors_ok and timestamps_ok and matrix_ok
    print(f"VERIFY RESULT : {'PASS' if passed else 'FAIL'}")
    return 0 if passed else 1


if __name__ == "__main__":
    sys.exit(main())
