#!/usr/bin/env python3
"""
Test de dégradation gracieuse HTTP 503 (code MODEL_NOT_LOADED) pour ai-inference.

Deux modes d'utilisation :
1. Mode autonome (hôte disposant de Python + Docker CLI) :
     python scripts/test_model_not_loaded.py
   Copie ai-inference/models dans un dossier temporaire SANS gcn_lstm_L48.keras
   (sans modifier ai-inference/models), démarre un conteneur éphémère sur le port 18000,
   vérifie :
     - GET  /models                  -> 200 (uniquement LSTM)
     - POST /predict model=GCN_LSTM  -> 503 avec code == "MODEL_NOT_LOADED"
     - POST /predict model=LSTM      -> 200
   puis arrête et supprime le conteneur éphémère et le dossier temporaire.

2. Mode ciblage d'un conteneur éphémère déjà démarré (ex. sous Windows sans Python local) :
     # 1) Copier ai-inference/models sans gcn_lstm_L48.keras vers un dossier temporaire $tmp
     # 2) docker run -d --rm --name uf-ai-503-test -v "${tmp}:/app/models:ro" <projet>-ai-inference
     # 3) Get-Content -Raw scripts/test_model_not_loaded.py | docker exec -i uf-ai-503-test python - --url http://127.0.0.1:8000
     # 4) docker stop uf-ai-503-test ; Remove-Item -Recurse -Force $tmp
"""

import argparse
import json
from pathlib import Path
import shutil
import subprocess
import sys
import tempfile
import time
from typing import Any, Optional, Tuple
import urllib.error
import urllib.request


def http_json(base_url: str, method: str, path: str, payload: Optional[dict] = None) -> Tuple[int, Any, str]:
    url = f"{base_url.rstrip('/')}{path}"
    data = None
    headers = {"Accept": "application/json"}
    if payload is not None:
        data = json.dumps(payload).encode("utf-8")
        headers["Content-Type"] = "application/json"

    req = urllib.request.Request(url, data=data, headers=headers, method=method)
    try:
        with urllib.request.urlopen(req, timeout=20.0) as resp:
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


def wait_until_ready(base_url: str, timeout_s: float = 45.0) -> None:
    deadline = time.time() + timeout_s
    while time.time() < deadline:
        try:
            st, body, _ = http_json(base_url, "GET", "/health")
            if st == 200 and isinstance(body, dict) and body.get("status") == "ok":
                return
        except Exception:  # noqa: BLE001
            pass
        time.sleep(1.0)
    raise TimeoutError(f"Service {base_url} non prêt après {timeout_s}s")


def verify_endpoints(base_url: str) -> int:
    wait_until_ready(base_url)
    window_48x50 = [[60.0] * 50 for _ in range(48)]

    st_h, body_h, _ = http_json(base_url, "GET", "/health")
    print(f"[GET /health] HTTP {st_h} -> {json.dumps(body_h, ensure_ascii=False)}")

    st_m, body_m, _ = http_json(base_url, "GET", "/models")
    print(f"[GET /models] HTTP {st_m} -> {json.dumps(body_m, ensure_ascii=False)}")

    st_gcn, body_gcn, raw_gcn = http_json(
        base_url,
        "POST",
        "/predict",
        {"model": "GCN_LSTM", "window": window_48x50},
    )
    print(f"[POST /predict model='GCN_LSTM'] HTTP {st_gcn} -> {json.dumps(body_gcn, ensure_ascii=False) if body_gcn else raw_gcn}")

    st_lstm, body_lstm, raw_lstm = http_json(
        base_url,
        "POST",
        "/predict",
        {"model": "LSTM", "window": window_48x50},
    )
    lstm_summary = (
        {
            "model": body_lstm.get("model"),
            "modelVersion": body_lstm.get("modelVersion"),
            "horizonMinutes": body_lstm.get("horizonMinutes"),
            "predictionsShape": [len(body_lstm.get("predictions", [])), len(body_lstm.get("predictions", [[]])[0])],
            "latencyMs": body_lstm.get("latencyMs"),
        }
        if isinstance(body_lstm, dict)
        else raw_lstm
    )
    print(f"[POST /predict model='LSTM'] HTTP {st_lstm} -> {json.dumps(lstm_summary, ensure_ascii=False)}")

    detail = body_gcn.get("detail", {}) if isinstance(body_gcn, dict) else {}
    code_val = detail.get("code") if isinstance(detail, dict) else None

    ok = (
        st_h == 200
        and isinstance(body_h, dict)
        and body_h.get("modelsLoaded") == ["LSTM"]
        and st_m == 200
        and isinstance(body_m, list)
        and [m.get("name") for m in body_m] == ["LSTM"]
        and st_gcn == 503
        and code_val == "MODEL_NOT_LOADED"
        and st_lstm == 200
    )
    print(f"\nRESULTAT TEST 503 MODEL_NOT_LOADED : {'PASS' if ok else 'FAIL'}")
    return 0 if ok else 1


def run_autonomous(image: str, port: int) -> int:
    repo_root = Path(__file__).resolve().parent.parent
    src_models = repo_root / "ai-inference" / "models"
    container_name = "uf-ai-503-test"

    with tempfile.TemporaryDirectory(prefix="uf_models_no_gcn_") as tmp_dir:
        tmp_path = Path(tmp_dir)
        for item in src_models.iterdir():
            if item.is_file() and item.name != "gcn_lstm_L48.keras":
                shutil.copy2(item, tmp_path / item.name)

        subprocess.run(["docker", "rm", "-f", container_name], capture_output=True, check=False)
        subprocess.run(
            [
                "docker",
                "run",
                "-d",
                "--rm",
                "--name",
                container_name,
                "-p",
                f"{port}:8000",
                "-v",
                f"{tmp_path}:/app/models:ro",
                image,
            ],
            check=True,
        )
        try:
            rc = verify_endpoints(f"http://localhost:{port}")
            logs = subprocess.run(["docker", "logs", container_name], capture_output=True, text=True, check=False)
            print("\n--- Journaux du conteneur éphémère ---")
            print(logs.stdout + logs.stderr)
            return rc
        finally:
            subprocess.run(["docker", "stop", container_name], capture_output=True, check=False)


def main() -> int:
    parser = argparse.ArgumentParser(description="Vérifie le code HTTP 503 MODEL_NOT_LOADED.")
    parser.add_argument("--url", default=None, help="URL d'un conteneur éphémère déjà lancé.")
    parser.add_argument("--image", default=None, help="Image Docker à utiliser (détectée via docker compose sinon).")
    parser.add_argument("--port", type=int, default=18000, help="Port local hôte en mode autonome.")
    args = parser.parse_args()

    if args.url:
        return verify_endpoints(args.url)
    image = args.image
    if not image:
        res = subprocess.run(["docker", "compose", "images", "-q", "ai-inference"], capture_output=True, text=True, check=False)
        image = res.stdout.strip() or "ai-inference"
    return run_autonomous(image, args.port)


if __name__ == "__main__":
    sys.exit(main())
