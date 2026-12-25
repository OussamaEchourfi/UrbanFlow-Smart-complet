#!/usr/bin/env python3
"""
Smoke test du service ai-inference (contrat REST Sprint 2 — UrbanFlow Smart).
Utilise exclusivement la bibliothèque standard Python (urllib, json, zipfile, struct, subprocess).

Pour le test HTTP 503 (MODEL_NOT_LOADED sur un conteneur éphémère privé de gcn_lstm_L48.keras),
voir le script dédié : scripts/test_model_not_loaded.py
"""

import ast
import io
import json
import math
import os
from pathlib import Path
import shutil
import struct
import subprocess
import sys
from typing import Any, Optional, Tuple
import urllib.error
import urllib.request
import zipfile


BASE_URL = os.environ.get("AI_INFERENCE_URL", "http://localhost:8000").rstrip("/")


def parse_npy(raw_bytes: bytes) -> Any:
    """Lit un tableau NumPy 1D ou 2D (.npy v1/v2, float32 ou float64) avec la bibliothèque standard."""
    buf = io.BytesIO(raw_bytes)
    magic = buf.read(6)
    if magic != b"\x93NUMPY":
        raise ValueError("En-tête .npy invalide")
    major, _minor = struct.unpack("BB", buf.read(2))
    if major == 1:
        (header_len,) = struct.unpack("<H", buf.read(2))
    elif major in (2, 3):
        (header_len,) = struct.unpack("<I", buf.read(4))
    else:
        raise ValueError(f"Version .npy non supportée : {major}")

    header_str = buf.read(header_len).decode("latin1").strip()
    header = ast.literal_eval(header_str)
    descr = header["descr"]
    shape = header["shape"]
    fortran_order = bool(header.get("fortran_order", False))
    if fortran_order:
        raise ValueError("Ordre Fortran non supporté par le lecteur stdlib")

    total = 1
    for dim in shape:
        total *= int(dim)

    fmt_map = {"<f4": f"<{total}f", "|f4": f"<{total}f", "<f8": f"<{total}d"}
    if descr not in fmt_map:
        raise ValueError(f"Type NumPy non supporté sans numpy : {descr}")
    fmt = fmt_map[descr]
    values = [float(v) for v in struct.unpack(fmt, buf.read(struct.calcsize(fmt)))]

    if len(shape) == 1:
        return values
    if len(shape) == 2:
        rows, cols = int(shape[0]), int(shape[1])
        return [values[r * cols : (r + 1) * cols] for r in range(rows)]
    raise ValueError(f"Dimension non supportée : {shape}")


def find_models_dir() -> Optional[Path]:
    script_dir = Path(__file__).resolve().parent if "__file__" in globals() else Path.cwd()
    candidates = [
        script_dir.parent / "ai-inference" / "models",
        Path.cwd() / "ai-inference" / "models",
        Path(os.environ.get("MODELS_DIR", "/app/models")),
    ]
    for path in candidates:
        if (path / "scaler.npz").is_file():
            return path
    return None


def load_artifacts() -> Tuple[list[float], Optional[list[list[float]]], str]:
    """Charge mean (50,) depuis scaler.npz et adjacency_normalized.npy (50, 50)."""
    models_dir = find_models_dir()
    if models_dir is None:
        return [60.0] * 50, None, "fallback_constant_60.0"

    scaler_path = models_dir / "scaler.npz"
    with zipfile.ZipFile(scaler_path, "r") as zf:
        names = zf.namelist()
        target = "mean.npy" if "mean.npy" in names else "mean"
        mean_vec = parse_npy(zf.read(target))

    adj_norm = None
    adj_norm_path = models_dir / "adjacency_normalized.npy"
    if adj_norm_path.is_file():
        adj_norm = parse_npy(adj_norm_path.read_bytes())

    return mean_vec, adj_norm, str(models_dir)


def http_json(method: str, path: str, payload: Optional[dict] = None, timeout: float = 30.0) -> Tuple[int, Any, str]:
    url = f"{BASE_URL}{path}"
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


DIRECT_KERAS_SCRIPT = r"""
import json
import os
from pathlib import Path
import keras
import numpy as np
import tensorflow as tf
import app.model_loader  # Enregistre GraphConv avant load_model

models_dir = Path(os.getenv("MODELS_DIR", "/app/models")).resolve()
meta = json.loads((models_dir / "meta.json").read_text(encoding="utf-8"))
scaler = np.load(models_dir / "scaler.npz")
mean = np.asarray(scaler["mean"], dtype="float32")
std = np.asarray(scaler["std"], dtype="float32")
std = np.where(std < 1e-8, np.float32(1.0), std)

win = np.tile(mean, (48, 1)).astype("float32")
x_norm = ((win - mean) / std).astype("float32")[np.newaxis, :, :]

mapping = {"LSTM": "lstm", "GCN_LSTM": "gcn_lstm"}
out = {}
for public_name, internal_name in mapping.items():
    filename = meta["models"][internal_name]
    model = keras.saving.load_model(models_dir / filename, compile=False)
    y_norm = model(tf.constant(x_norm), training=False).numpy()[0]
    y_denorm = y_norm * std + mean
    out[public_name] = y_denorm.tolist()

print(json.dumps(out))
"""


def run_direct_keras() -> dict:
    if shutil.which("docker") is not None:
        cmd = ["docker", "compose", "exec", "-T", "ai-inference", "python", "-c", DIRECT_KERAS_SCRIPT]
    else:
        cmd = [sys.executable, "-c", DIRECT_KERAS_SCRIPT]

    proc = subprocess.run(cmd, capture_output=True, text=True, check=False)
    if proc.returncode != 0:
        raise RuntimeError(
            f"Keras direct execution failed (code {proc.returncode}):\n"
            f"STDOUT: {proc.stdout}\nSTDERR: {proc.stderr}"
        )
    lines = [line.strip() for line in proc.stdout.splitlines() if line.strip()]
    return json.loads(lines[-1])


def main() -> int:
    results: list[Tuple[str, bool, str]] = []

    def record(name: str, passed: bool, detail: str) -> None:
        results.append((name, passed, detail))
        tag = "PASS" if passed else "FAIL"
        print(f"[{tag}] {name} — {detail}")

    mean_vec, adj_norm, artifacts_src = load_artifacts()
    print(f"Target URL : {BASE_URL}")
    print(f"Artifacts  : {artifacts_src} (n_sensors={len(mean_vec)})")

    window_48x50 = [list(mean_vec) for _ in range(48)]

    # 1. GET /health
    st_h, body_h, raw_h = http_json("GET", "/health")
    ok_h = (
        st_h == 200
        and isinstance(body_h, dict)
        and body_h.get("status") == "ok"
        and body_h.get("modelsLoaded") == ["LSTM", "GCN_LSTM"]
        and isinstance(body_h.get("trainingEnvironment"), dict)
        and isinstance(body_h.get("runtimeEnvironment"), dict)
        and isinstance(body_h["runtimeEnvironment"].get("gpuVisible"), bool)
    )
    record("GET /health", ok_h, f"HTTP {st_h}, modelsLoaded={body_h.get('modelsLoaded') if isinstance(body_h, dict) else raw_h}")

    # 2. GET /models
    st_m, body_m, raw_m = http_json("GET", "/models")
    ok_m = (
        st_m == 200
        and isinstance(body_m, list)
        and len(body_m) == 2
        and [item.get("name") for item in body_m] == ["LSTM", "GCN_LSTM"]
        and all(
            isinstance(item.get("version"), str)
            and len(item["version"]) > 0
            and isinstance(item.get("loadedAt"), str)
            and item["loadedAt"].endswith("Z")
            and item.get("windowLength") == 48
            and item.get("nSensors") == 50
            for item in body_m
        )
    )
    versions_summary = (
        ", ".join(f"{it.get('name')}={it.get('version')}" for it in body_m)
        if isinstance(body_m, list)
        else raw_m
    )
    record("GET /models", ok_m, f"HTTP {st_m}, count={len(body_m) if isinstance(body_m, list) else 'N/A'} ({versions_summary})")

    # 3. GET /metadata
    st_meta, body_meta, _ = http_json("GET", "/metadata")
    ok_meta = (
        st_meta == 200
        and isinstance(body_meta, dict)
        and "trainingEnvironment" in body_meta
        and "runtimeEnvironment" in body_meta
        and "environment" not in body_meta
    )
    record("GET /metadata", ok_meta, f"HTTP {st_meta}, trainingEnvironment & runtimeEnvironment present")

    # 4 & 5. POST /predict for LSTM and GCN_LSTM
    expected_keys = {"model", "modelVersion", "horizonMinutes", "predictions", "latencyMs"}
    rest_preds: dict[str, list[list[float]]] = {}
    for model_name in ("LSTM", "GCN_LSTM"):
        st_p, body_p, raw_p = http_json("POST", "/predict", {"model": model_name, "window": window_48x50})
        if st_p == 200 and isinstance(body_p, dict):
            preds = body_p.get("predictions", [])
            shape_ok = len(preds) == 3 and all(isinstance(r, list) and len(r) == 50 for r in preds)
            finite_ok = shape_ok and all(isinstance(v, (int, float)) and math.isfinite(v) for r in preds for v in r)
            keys_ok = set(body_p.keys()) == expected_keys
            ver = body_p.get("modelVersion", "")
            lat = body_p.get("latencyMs", -1.0)
            ok_p = (
                keys_ok
                and body_p.get("model") == model_name
                and isinstance(ver, str)
                and len(ver) > 0
                and body_p.get("horizonMinutes") == [5, 10, 15]
                and finite_ok
                and isinstance(lat, (int, float))
                and lat > 0
            )
            if shape_ok:
                rest_preds[model_name] = preds
            record(
                f"POST /predict ({model_name})",
                ok_p,
                f"HTTP {st_p}, version={ver}, shape=(3,50), latencyMs={lat} ms",
            )
        else:
            record(f"POST /predict ({model_name})", False, f"HTTP {st_p}: {raw_p}")

    # 6. Direct Keras numerical consistency (<= 1e-3)
    direct = run_direct_keras()
    for model_name in ("LSTM", "GCN_LSTM"):
        if model_name in rest_preds and model_name in direct:
            max_diff = max(
                abs(float(rest_preds[model_name][h][s]) - float(direct[model_name][h][s]))
                for h in range(3)
                for s in range(50)
            )
            record(
                f"Keras consistency ({model_name})",
                max_diff <= 1e-3,
                f"max_abs_diff={max_diff:.6e} (tol=1e-3)",
            )
        else:
            record(f"Keras consistency ({model_name})", False, "predictions unavailable")

    # 7. Invalid window 12x50 -> 422
    window_12x50 = [list(mean_vec) for _ in range(12)]
    st_12, body_12, _ = http_json("POST", "/predict", {"model": "GCN_LSTM", "window": window_12x50})
    record("POST /predict window 12x50 -> 422", st_12 == 422, f"HTTP {st_12}, detail={body_12}")

    # 8. Invalid window 48x30 -> 422
    window_48x30 = [list(mean_vec[:30]) for _ in range(48)]
    st_30, body_30, _ = http_json("POST", "/predict", {"model": "GCN_LSTM", "window": window_48x30})
    record("POST /predict window 48x30 -> 422", st_30 == 422, f"HTTP {st_30}, detail={body_30}")

    # 9. Unknown model "FOO" -> 422
    st_foo, body_foo, _ = http_json("POST", "/predict", {"model": "FOO", "window": window_48x50})
    record("POST /predict model 'FOO' -> 422", st_foo == 422, f"HTTP {st_foo}")

    # 10. Valid adjacency = adjacency_normalized.npy -> 200
    if adj_norm is not None:
        st_adj_ok, body_adj_ok, raw_adj_ok = http_json(
            "POST",
            "/predict",
            {"model": "GCN_LSTM", "window": window_48x50, "adjacency": adj_norm},
        )
        ok_adj = st_adj_ok == 200 and isinstance(body_adj_ok, dict) and len(body_adj_ok.get("predictions", [])) == 3
        record(
            "POST /predict valid adjacency -> 200",
            ok_adj,
            f"HTTP {st_adj_ok}, latencyMs={body_adj_ok.get('latencyMs') if isinstance(body_adj_ok, dict) else raw_adj_ok} ms",
        )
    else:
        record("POST /predict valid adjacency -> 200", False, "adjacency_normalized.npy not found")

    # 11. Incoherent adjacency (identity 50x50) -> 422
    identity_50 = [[1.0 if i == j else 0.0 for j in range(50)] for i in range(50)]
    st_adj_bad, body_adj_bad, _ = http_json(
        "POST",
        "/predict",
        {"model": "GCN_LSTM", "window": window_48x50, "adjacency": identity_50},
    )
    record("POST /predict identity adjacency -> 422", st_adj_bad == 422, f"HTTP {st_adj_bad}, detail={body_adj_bad}")

    # Summary Table
    print("\n" + "=" * 86)
    print(f"{'TEST CASE':<44} | {'STATUS':<6} | {'DETAILS'}")
    print("-" * 86)
    for name, passed, detail in results:
        short_detail = detail if len(detail) <= 55 else detail[:52] + "..."
        print(f"{name:<44} | {'PASS' if passed else 'FAIL':<6} | {short_detail}")
    print("=" * 86)

    failed_count = sum(1 for _, passed, _ in results if not passed)
    print(f"TOTAL: {len(results) - failed_count}/{len(results)} PASS")
    return 0 if failed_count == 0 else 1


if __name__ == "__main__":
    sys.exit(main())
