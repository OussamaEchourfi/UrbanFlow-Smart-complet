#!/usr/bin/env python3
"""
Génère de façon reproductible (graine 42) les jeux de données CSV pour JMeter :
- tests/jmeter/data/predictions.csv (3000 lignes)
- tests/jmeter/data/reads.csv (3000 lignes)
"""

import csv
import datetime as dt
import pathlib
import random

ORIGIN = dt.datetime(2012, 5, 1, 0, 0, 0, tzinfo=dt.timezone.utc)
STEP = dt.timedelta(minutes=5)
MIN_TEST_INDEX = 10818  # 2012-06-07T13:30:00Z
MAX_TEST_INDEX = 12668  # garantit +5/+10/+15 min en base (max = 12671)
ROW_COUNT = 3000


def idx_to_iso(idx: int) -> str:
    return (ORIGIN + idx * STEP).strftime("%Y-%m-%dT%H:%M:%SZ")


def main() -> None:
    rng = random.Random(42)
    out_dir = pathlib.Path(__file__).resolve().parent.parent / "tests" / "jmeter" / "data"
    out_dir.mkdir(parents=True, exist_ok=True)

    pred_path = out_dir / "predictions.csv"
    reads_path = out_dir / "reads.csv"

    pred_indices = []
    read_indices = []

    with pred_path.open("w", encoding="utf-8", newline="") as f:
        writer = csv.writer(f, lineterminator="\n")
        writer.writerow(["sensorId", "referenceTime"])
        for _ in range(ROW_COUNT):
            sensor_id = rng.randint(1, 50)
            idx = rng.randint(MIN_TEST_INDEX, MAX_TEST_INDEX)
            pred_indices.append(idx)
            writer.writerow([sensor_id, idx_to_iso(idx)])

    with reads_path.open("w", encoding="utf-8", newline="") as f:
        writer = csv.writer(f, lineterminator="\n")
        writer.writerow(["sensorId", "endTime", "fromTime"])
        for _ in range(ROW_COUNT):
            sensor_id = rng.randint(1, 50)
            idx = rng.randint(MIN_TEST_INDEX, MAX_TEST_INDEX)
            read_indices.append(idx)
            end_dt = ORIGIN + idx * STEP
            from_dt = end_dt - dt.timedelta(minutes=60)
            writer.writerow([
                sensor_id,
                end_dt.strftime("%Y-%m-%dT%H:%M:%SZ"),
                from_dt.strftime("%Y-%m-%dT%H:%M:%SZ"),
            ])

    print(f"predictions.csv : {ROW_COUNT} lignes | plage [{idx_to_iso(min(pred_indices))} .. {idx_to_iso(max(pred_indices))}]")
    print("  Exemples :", pred_path.read_text(encoding="utf-8").splitlines()[1:4])
    print(f"reads.csv       : {ROW_COUNT} lignes | plage [{idx_to_iso(min(read_indices))} .. {idx_to_iso(max(read_indices))}]")
    print("  Exemples :", reads_path.read_text(encoding="utf-8").splitlines()[1:4])


if __name__ == "__main__":
    main()
