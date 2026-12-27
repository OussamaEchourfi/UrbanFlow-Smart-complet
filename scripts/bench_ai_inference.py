#!/usr/bin/env python3
"""
Banc d'essai pour ai-inference (POST /predict en alternance LSTM / GCN_LSTM).
Bibliothèque standard uniquement.
"""

import argparse
import csv
import json
import pathlib
import random
import threading
import time
import urllib.error
import urllib.request

TEST_START_INDEX = 10771
WINDOW_LEN = 48


def load_test_windows(csv_path: pathlib.Path, meta_path: pathlib.Path, seed: int = 42, count: int = 64):
    meta = json.loads(meta_path.read_text(encoding="utf-8"))
    indices = [int(i) for i in meta["sensor_indices_pems228"]]

    rows = []
    with csv_path.open("r", encoding="utf-8") as f:
        reader = csv.reader(f)
        for row in reader:
            if not row:
                continue
            try:
                float(row[0])
            except ValueError:
                continue
            rows.append([float(row[idx]) for idx in indices])

    rng = random.Random(seed)
    max_start = len(rows) - WINDOW_LEN
    windows = []
    for _ in range(count):
        start = rng.randint(TEST_START_INDEX, max_start)
        windows.append(rows[start : start + WINDOW_LEN])
    return windows


def percentile(sorted_vals: list[float], p: float) -> float:
    if not sorted_vals:
        return 0.0
    k = (len(sorted_vals) - 1) * p
    f = int(k)
    c = min(f + 1, len(sorted_vals) - 1)
    if f == c:
        return sorted_vals[f]
    return sorted_vals[f] + (sorted_vals[c] - sorted_vals[f]) * (k - f)


def main() -> int:
    parser = argparse.ArgumentParser(description="Banc d'essai ai-inference")
    parser.add_argument("--api", default="http://ai-inference:8000")
    parser.add_argument("--csv", default="data/PeMSD7_V_228.csv")
    parser.add_argument("--meta", default="ai-inference/models/meta.json")
    parser.add_argument("--clients", type=int, default=4)
    parser.add_argument("--seconds", type=int, default=30)
    args = parser.parse_args()

    windows = load_test_windows(pathlib.Path(args.csv), pathlib.Path(args.meta))
    url = args.api.rstrip("/") + "/predict"

    latencies: list[float] = []
    errors = 0
    lock = threading.Lock()
    stop_at = time.perf_counter() + args.seconds

    def worker(tid: int):
        nonlocal errors
        rng = random.Random(1000 + tid)
        step = tid
        while time.perf_counter() < stop_at:
            model = "LSTM" if step % 2 == 0 else "GCN_LSTM"
            step += 1
            win = windows[rng.randrange(len(windows))]
            payload = json.dumps({"model": model, "window": win}).encode("utf-8")
            req = urllib.request.Request(
                url,
                data=payload,
                headers={"Content-Type": "application/json"},
                method="POST",
            )
            t0 = time.perf_counter()
            try:
                with urllib.request.urlopen(req, timeout=30) as resp:
                    _ = resp.read()
                    if resp.status != 200:
                        with lock:
                            errors += 1
                        continue
                dt_ms = (time.perf_counter() - t0) * 1000.0
                with lock:
                    latencies.append(dt_ms)
            except Exception:
                with lock:
                    errors += 1

    t_start = time.perf_counter()
    threads = [threading.Thread(target=worker, args=(i,), daemon=True) for i in range(args.clients)]
    for t in threads:
        t.start()
    for t in threads:
        t.join()
    elapsed = time.perf_counter() - t_start

    latencies.sort()
    ok_count = len(latencies)
    rps = ok_count / elapsed if elapsed > 0 else 0.0
    p50 = percentile(latencies, 0.50)
    p95 = percentile(latencies, 0.95)
    print(f"clients={args.clients} | duration={elapsed:.1f}s | ok={ok_count} | pred/s={rps:.2f} | p50={p50:.1f}ms | p95={p95:.1f}ms | errors={errors}")
    return 0 if errors == 0 else 1


if __name__ == "__main__":
    raise SystemExit(main())
