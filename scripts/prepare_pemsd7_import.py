#!/usr/bin/env python3
"""
Préparation du fichier d'import long data/pemsd7_v50_long.csv à partir de data/PeMSD7_V_228.csv.

Convention d'horodatage synthétique (démo UrbanFlow Smart) :
  timestamp(ligne i, base 0) = 2012-05-01T00:00:00Z + 5 minutes * i   (sans trous, i = 0..12671)
"""

import argparse
import csv
from datetime import datetime, timedelta, timezone
import json
from pathlib import Path
import sys
import urllib.error
import urllib.request

import numpy as np


BASE_EPOCH_UTC = datetime(2012, 5, 1, 0, 0, 0, tzinfo=timezone.utc)
STEP_MINUTES = 5


def load_speeds_csv(csv_path: Path) -> tuple[np.ndarray, bool]:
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
    arr = np.asarray(rows, dtype=np.float64)
    if arr.shape != (12672, 228):
        raise ValueError(f"Forme inattendue pour {csv_path} : {arr.shape}, attendu (12672, 228).")
    return arr, has_header


def fetch_sensor_id_by_external_id(road_network_api: str) -> dict[int, int]:
    url = f"{road_network_api.rstrip('/')}/api/sensors?size=500"
    req = urllib.request.Request(url, headers={"Accept": "application/json"}, method="GET")
    try:
        with urllib.request.urlopen(req, timeout=20.0) as resp:
            payload = json.loads(resp.read().decode("utf-8"))
    except urllib.error.URLError as exc:
        raise RuntimeError(f"Impossible d'interroger {url} : {exc}") from exc

    content = payload.get("content", [])
    mapping: dict[int, int] = {}
    for item in content:
        mapping[int(item["externalId"])] = int(item["id"])
    return mapping


def format_iso_utc(dt: datetime) -> str:
    return dt.strftime("%Y-%m-%dT%H:%M:%SZ")


def main() -> int:
    parser = argparse.ArgumentParser(description="Génère data/pemsd7_v50_long.csv (633 600 lignes).")
    parser.add_argument(
        "--api",
        default="http://road-network-service:8081",
        help="URL de road-network-service (défaut: http://road-network-service:8081)",
    )
    args = parser.parse_args()

    repo_root = Path(__file__).resolve().parent.parent
    v_csv_path = repo_root / "data" / "PeMSD7_V_228.csv"
    if not v_csv_path.is_file():
        print(f"ERREUR : fichier introuvable : {v_csv_path}", file=sys.stderr)
        return 2

    meta_path = repo_root / "ai-inference" / "models" / "meta.json"
    meta = json.loads(meta_path.read_text(encoding="utf-8"))
    sensor_indices_pems228: list[int] = [int(i) for i in meta["sensor_indices_pems228"]]

    speeds_228, has_header = load_speeds_csv(v_csv_path)
    print(f"Source chargée : {v_csv_path} | shape={speeds_228.shape} | has_header={has_header}")

    ext_to_sensor_id = fetch_sensor_id_by_external_id(args.api)
    missing_ext = [ext for ext in sensor_indices_pems228 if ext not in ext_to_sensor_id]
    if missing_ext:
        print(
            f"ERREUR : externalId(s) introuvable(s) dans road-network-service : {missing_ext}",
            file=sys.stderr,
        )
        return 1

    # Associe chaque colonne sélectionnée à son sensor.id et trie par sensor.id croissant
    col_sensor_pairs = sorted(
        [(ext_to_sensor_id[ext], col_idx) for col_idx, ext in zip(sensor_indices_pems228, sensor_indices_pems228)],
        key=lambda pair: pair[0],
    )

    selected_cols = [col_idx for _, col_idx in col_sensor_pairs]
    ordered_sensor_ids = [sid for sid, _ in col_sensor_pairs]
    speeds_50 = speeds_228[:, selected_cols]

    out_path = repo_root / "data" / "pemsd7_v50_long.csv"
    n_steps, n_sensors = speeds_50.shape
    step_delta = timedelta(minutes=STEP_MINUTES)

    first_ts_str = format_iso_utc(BASE_EPOCH_UTC)
    last_ts_str = format_iso_utc(BASE_EPOCH_UTC + step_delta * (n_steps - 1))

    written_rows = 0
    with out_path.open("w", encoding="utf-8", newline="\n") as out_f:
        out_f.write("sensorId,timestamp,speed\n")
        chunk_lines: list[str] = []
        for t_idx in range(n_steps):
            ts_str = format_iso_utc(BASE_EPOCH_UTC + step_delta * t_idx)
            row_vals = speeds_50[t_idx]
            for s_pos in range(n_sensors):
                chunk_lines.append(f"{ordered_sensor_ids[s_pos]},{ts_str},{row_vals[s_pos]:g}\n")
                written_rows += 1
            if len(chunk_lines) >= 25000:
                out_f.writelines(chunk_lines)
                chunk_lines.clear()
        if chunk_lines:
            out_f.writelines(chunk_lines)

    file_size = out_path.stat().st_size
    min_speed = float(np.min(speeds_50))
    max_speed = float(np.max(speeds_50))

    print(f"Fichier généré : {out_path}")
    print(f"  - Nombre de lignes écrites : {written_rows} (attendu : 633600)")
    print(f"  - Premier timestamp        : {first_ts_str}")
    print(f"  - Dernier timestamp        : {last_ts_str}")
    print(f"  - Vitesse min / max        : min={min_speed}, max={max_speed}")
    print(f"  - Taille du fichier        : {file_size} octets ({file_size / (1024 * 1024):.2f} Mio)")
    return 0


if __name__ == "__main__":
    sys.exit(main())
