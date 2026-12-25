#!/usr/bin/env python3
"""
Seed du graphe routier PeMSD7 (50 capteurs) dans road-network-service
et vérification de conformité numérique avec ai-inference/models/adjacency_normalized.npy.
"""

import argparse
import csv
import json
from pathlib import Path
import sys
from typing import Any, Optional, Tuple
import urllib.error
import urllib.request

import numpy as np


def find_distance_csv(repo_root: Path) -> Optional[Path]:
    preferred = repo_root / "data" / "PeMSD7_W_228.csv"
    if preferred.is_file():
        return preferred

    for candidate in repo_root.rglob("PeMSD7_W_228.csv"):
        if ".git" not in candidate.parts and candidate.is_file():
            return candidate
    return None


def load_distance_matrix(csv_path: Path) -> Tuple[np.ndarray, bool]:
    """Charge PeMSD7_W_228.csv en détectant automatiquement la présence éventuelle d'un en-tête."""
    rows: list[list[float]] = []
    has_header = False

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
                    has_header = True
                    continue
            else:
                rows.append([float(tok) for tok in tokens])

    matrix = np.asarray(rows, dtype=np.float64)
    if matrix.shape != (228, 228):
        raise ValueError(f"Forme invalide pour {csv_path} : reçu {matrix.shape}, attendu (228, 228).")
    return matrix, has_header


def http_json(base_url: str, method: str, path: str, payload: Optional[dict] = None) -> Tuple[int, Any, str]:
    url = f"{base_url.rstrip('/')}{path}"
    data = None
    headers = {"Accept": "application/json"}
    if payload is not None:
        data = json.dumps(payload).encode("utf-8")
        headers["Content-Type"] = "application/json"

    req = urllib.request.Request(url, data=data, headers=headers, method=method)
    try:
        with urllib.request.urlopen(req, timeout=60.0) as resp:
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
    parser = argparse.ArgumentParser(description="Seed PeMSD7 road network (50 sensors) into road-network-service.")
    parser.add_argument(
        "--api",
        default="http://road-network-service:8081",
        help="URL de base de road-network-service (défaut: http://road-network-service:8081)",
    )
    args = parser.parse_args()

    repo_root = Path(__file__).resolve().parent.parent
    csv_path = find_distance_csv(repo_root)
    if csv_path is None:
        print(
            "ERREUR : fichier 'data/PeMSD7_W_228.csv' introuvable dans le dépôt.\n"
            "Veuillez fournir le fichier réel 'PeMSD7_W_228.csv' (matrice de distances 228x228) dans 'data/'.",
            file=sys.stderr,
        )
        return 2

    meta_path = repo_root / "ai-inference" / "models" / "meta.json"
    adj_norm_path = repo_root / "ai-inference" / "models" / "adjacency_normalized.npy"
    if not meta_path.is_file() or not adj_norm_path.is_file():
        print("ERREUR : meta.json ou adjacency_normalized.npy introuvable dans ai-inference/models/.", file=sys.stderr)
        return 2

    dist_228, has_header = load_distance_matrix(csv_path)
    print(f"CSV distances chargé : {csv_path} | shape={dist_228.shape} | has_header={has_header}")

    meta = json.loads(meta_path.read_text(encoding="utf-8"))
    sensor_indices: list[int] = [int(i) for i in meta["sensor_indices_pems228"]]
    sub_distances = dist_228[np.ix_(sensor_indices, sensor_indices)]
    print(f"Sous-matrice extraite : shape={sub_distances.shape} | externalIds={sensor_indices[:5]}...{sensor_indices[-3:]}")

    # 1. Import transactionnel du graphe
    st_imp, body_imp, raw_imp = http_json(
        args.api,
        "POST",
        "/api/graph/import",
        {
            "externalIds": sensor_indices,
            "distances": sub_distances.tolist(),
        },
    )
    if st_imp != 201 or not isinstance(body_imp, dict):
        print(f"ERREUR POST /api/graph/import -> HTTP {st_imp}\n{raw_imp}", file=sys.stderr)
        return 1

    sensors = body_imp.get("sensors", [])
    edges = body_imp.get("edges", [])
    n_sensors = len(sensors)
    n_edges = len(edges)

    out_deg = {int(s["id"]): 0 for s in sensors}
    for edge in edges:
        src_id = int(edge["sourceId"])
        out_deg[src_id] = out_deg.get(src_id, 0) + 1

    min_neighbors = min(out_deg.values()) if out_deg else 0
    max_neighbors = max(out_deg.values()) if out_deg else 0

    print(f"POST /api/graph/import -> HTTP {st_imp}")
    print(f"  - Capteurs en base        : {n_sensors} (attendu : 50)")
    print(f"  - Arêtes en base          : {n_edges} (attendu : 456)")
    print(f"  - Voisins par capteur     : min={min_neighbors}, max={max_neighbors} (attendu : 0 à 14)")

    # 2. Vérification de la matrice d'adjacence normalisée
    st_adj, body_adj, raw_adj = http_json(args.api, "GET", "/api/graph/adjacency")
    if st_adj != 200 or not isinstance(body_adj, dict):
        print(f"ERREUR GET /api/graph/adjacency -> HTTP {st_adj}\n{raw_adj}", file=sys.stderr)
        return 1

    service_adj = np.asarray(body_adj["values"], dtype=np.float64)
    model_adj = np.asarray(np.load(adj_norm_path), dtype=np.float64)
    normalization = body_adj.get("normalization")

    if service_adj.shape != model_adj.shape:
        print(
            f"ERREUR dimension adjacence : service={service_adj.shape} vs modèle={model_adj.shape}",
            file=sys.stderr,
        )
        return 1

    abs_diff = np.abs(service_adj - model_adj)
    max_diff = float(np.max(abs_diff))
    print(f"GET /api/graph/adjacency -> HTTP {st_adj} | normalization='{normalization}'")
    print(f"  - Écart maximal |service - adjacency_normalized.npy| = {max_diff:.6e} (tolérance : 1.0e-4)")

    passed = (max_diff <= 1e-4) and (n_edges == 456) and (n_sensors == 50)
    if not passed:
        flat_indices = np.argsort(abs_diff.ravel())[::-1][:5]
        print("  - Top 5 des plus grands écarts :")
        for flat_idx in flat_indices:
            r, c = divmod(int(flat_idx), model_adj.shape[1])
            print(
                f"    (row={r}, col={c}) service={service_adj[r, c]:.8f} | "
                f"modèle={model_adj[r, c]:.8f} | diff={abs_diff[r, c]:.6e}"
            )
        print("SEED RESULT : FAIL")
        return 1

    print("SEED RESULT : PASS")
    return 0


if __name__ == "__main__":
    sys.exit(main())
