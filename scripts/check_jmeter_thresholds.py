#!/usr/bin/env python3
"""
Vérifie les seuils JMeter à partir de tests/jmeter/reports/<profil>/html/statistics.json
et tests/jmeter/thresholds.json.
"""

import argparse
import json
import pathlib
import sys


def main() -> int:
    parser = argparse.ArgumentParser(description="Vérification des seuils JMeter")
    parser.add_argument("--profile", required=True, help="Nom du profil (ex: load)")
    parser.add_argument("--stats", help="Chemin vers statistics.json")
    parser.add_argument("--thresholds", default="tests/jmeter/thresholds.json", help="Chemin vers thresholds.json")
    args = parser.parse_args()

    thresholds_path = pathlib.Path(args.thresholds)
    all_thresholds = json.loads(thresholds_path.read_text(encoding="utf-8"))

    if args.profile not in all_thresholds:
        print(f"Profil '{args.profile}' absent de {thresholds_path} -> INFORMATIF (aucun seuil bloquant).")
        return 0

    profile_rules = all_thresholds[args.profile]
    stats_path = pathlib.Path(args.stats) if args.stats else pathlib.Path(f"tests/jmeter/reports/{args.profile}/html/statistics.json")
    if not stats_path.exists():
        print(f"ERREUR : fichier statistics.json introuvable : {stats_path}", file=sys.stderr)
        return 2

    stats = json.loads(stats_path.read_text(encoding="utf-8"))

    print(f"\n=== Vérification des seuils JMeter (profil : {args.profile}) ===")
    print(f"{'LIBELLÉ':<26} | {'ERR %':>7} | {'MAX %':>6} | {'P95 ms':>9} | {'MAX P95':>8} | STATUT")
    print("-" * 78)

    failed = False
    for label, rule in profile_rules.items():
        entry = stats.get(label)
        if not entry:
            print(f"{label:<26} | {'N/A':>7} | {rule['maxErrorPct']:>6.1f} | {'N/A':>9} | {rule['maxPct95Ms']:>8} | FAIL (absent)")
            failed = True
            continue

        err_pct = float(entry.get("errorPct", 0.0))
        p95 = float(entry.get("pct2ResTime", entry.get("pct95ResTime", 0.0)))
        p99 = float(entry.get("pct3ResTime", entry.get("pct99ResTime", 0.0)))

        ok_err = err_pct <= float(rule["maxErrorPct"])
        ok_p95 = p95 <= float(rule["maxPct95Ms"])
        ok_p99 = True
        if "maxPct99Ms" in rule:
            ok_p99 = p99 <= float(rule["maxPct99Ms"])

        ok = ok_err and ok_p95 and ok_p99
        if not ok:
            failed = True
        status = "PASS" if ok else "FAIL"
        print(f"{label:<26} | {err_pct:>6.2f}% | {rule['maxErrorPct']:>5.1f}% | {p95:>9.1f} | {rule['maxPct95Ms']:>8} | {status}")

    print("-" * 78)
    print(f"RÉSULTAT SEUILS ({args.profile}) : {'FAIL' if failed else 'PASS'}")
    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main())
