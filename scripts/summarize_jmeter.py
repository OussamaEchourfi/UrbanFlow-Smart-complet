#!/usr/bin/env python3
"""
Génère tests/jmeter/RESULTS.md à partir des statistics.json, docker-stats.csv et results.jtl
des profils exécutés. Calcule le CPU moyen et pic uniquement sur la fenêtre de charge réelle
(régime établi : [début JTL + rampUp .. début JTL + duration]). Ne contient aucun secret.
"""

import argparse
import csv
import datetime as dt
import json
import pathlib
import re
from collections import Counter

PROFILE_WINDOWS = {
    "baseline": (5, 60),
    "load": (20, 120),
    "stress25": (30, 120),
    "stress50": (30, 120),
}


def parse_mem_mib(mem_str: str) -> float:
    used = mem_str.split("/")[0].strip()
    m = re.match(r"^([0-9.]+)\s*([A-Za-z]+)$", used)
    if not m:
        return 0.0
    val = float(m.group(1))
    unit = m.group(2).lower()
    if unit.startswith("g"):
        return val * 1024.0
    if unit.startswith("k"):
        return val / 1024.0
    return val


def get_jtl_steady_window(jtl_path: pathlib.Path, ramp_up_sec: int, duration_sec: int):
    if not jtl_path.exists():
        return None
    min_ts = None
    with jtl_path.open("r", encoding="utf-8", errors="replace") as f:
        reader = csv.DictReader(f)
        for row in reader:
            try:
                ts_ms = int(row["timeStamp"])
            except (KeyError, ValueError, TypeError):
                continue
            if min_ts is None or ts_ms < min_ts:
                min_ts = ts_ms
    if min_ts is None:
        return None
    start_sec = (min_ts / 1000.0) + ramp_up_sec
    end_sec = (min_ts / 1000.0) + duration_sec
    return start_sec, end_sec


def parse_docker_stats(csv_path: pathlib.Path, window: tuple[float, float] | None):
    stats = {}
    if not csv_path.exists():
        return stats
    with csv_path.open("r", encoding="utf-8", errors="replace") as f:
        reader = csv.reader(f)
        for row in reader:
            if len(row) < 4 or row[0].lstrip("\ufeff") == "timestamp" or row[1].strip() == "name":
                continue
            ts_str, name, cpu_str, mem_str = row[0].lstrip("\ufeff").strip(), row[1].strip(), row[2].strip(), row[3].strip()
            try:
                ts_epoch = dt.datetime.fromisoformat(ts_str.replace("Z", "+00:00")).timestamp()
            except ValueError:
                continue
            if window is not None and (ts_epoch < window[0] or ts_epoch > window[1]):
                continue
            try:
                cpu = float(cpu_str.rstrip("%"))
            except ValueError:
                cpu = 0.0
            mem_mib = parse_mem_mib(mem_str)
            cur = stats.get(name, {"cpu_sum": 0.0, "cpu_cnt": 0, "cpu_peak": 0.0, "mem_mib": 0.0, "mem_raw": mem_str})
            cur["cpu_sum"] += cpu
            cur["cpu_cnt"] += 1
            if cpu > cur["cpu_peak"]:
                cur["cpu_peak"] = cpu
            if mem_mib > cur["mem_mib"]:
                cur["mem_mib"] = mem_mib
                cur["mem_raw"] = mem_str.split("/")[0].strip()
            stats[name] = cur

    for name, cur in stats.items():
        cur["cpu_avg"] = (cur["cpu_sum"] / cur["cpu_cnt"]) if cur["cpu_cnt"] > 0 else 0.0
    return stats


def parse_jtl_errors(jtl_path: pathlib.Path):
    counts = Counter()
    if not jtl_path.exists():
        return counts
    with jtl_path.open("r", encoding="utf-8", errors="replace") as f:
        reader = csv.DictReader(f)
        for row in reader:
            success = str(row.get("success", "")).strip().lower()
            if success == "false":
                label = row.get("label", "?")
                code = row.get("responseCode", "?")
                msg = " ".join((row.get("failureMessage") or row.get("responseMessage") or "").split())
                if len(msg) > 120:
                    msg = msg[:117] + "..."
                counts[(label, code, msg)] += 1
    return counts


def main() -> int:
    parser = argparse.ArgumentParser(description="Génère tests/jmeter/RESULTS.md")
    parser.add_argument("--profiles", nargs="+", default=["baseline", "load", "stress25", "stress50"])
    parser.add_argument("--cpus", default="N/A")
    parser.add_argument("--ram", default="N/A")
    parser.add_argument("--reports-dir", default="tests/jmeter/reports")
    parser.add_argument("--output", default="tests/jmeter/RESULTS.md")
    args = parser.parse_args()

    reports_dir = pathlib.Path(args.reports_dir)
    out_path = pathlib.Path(args.output)
    now_utc = dt.datetime.now(dt.timezone.utc).strftime("%Y-%m-%d %H:%M:%S UTC")

    lines = [
        "# Résultats des tests de charge JMeter — UrbanFlow Smart",
        "",
        f"- **Date d'exécution** : {now_utc}",
        "- **Outil** : Apache JMeter `5.6.3`",
        f"- **Ressources Docker hôte** : `{args.cpus}` CPU | `{args.ram}` RAM",
        "- **Limites** : JMeter, les services et TensorFlow en CPU partagent la même machine : valeurs indicatives, non représentatives d'une production.",
        "",
    ]

    for profile in args.profiles:
        stats_file = reports_dir / profile / "html" / "statistics.json"
        if not stats_file.exists():
            continue
        stats = json.loads(stats_file.read_text(encoding="utf-8"))

        lines.append(f"## Profil `{profile}`")
        lines.append("")
        lines.append("| Libellé | Échantillons | Erreurs % | Moyenne (ms) | Médiane (ms) | p90 (ms) | p95 (ms) | p99 (ms) | Max (ms) | Débit (req/s) |")
        lines.append("|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|")

        ordered_keys = [k for k in stats.keys() if k != "Total"]
        if "Total" in stats:
            ordered_keys.append("Total")

        for k in ordered_keys:
            s = stats[k]
            lines.append(
                f"| {k} | {s.get('sampleCount', 0)} | {s.get('errorPct', 0.0):.2f}% | "
                f"{s.get('meanResTime', 0.0):.1f} | {s.get('medianResTime', 0.0):.1f} | "
                f"{s.get('pct1ResTime', 0.0):.1f} | {s.get('pct2ResTime', 0.0):.1f} | "
                f"{s.get('pct3ResTime', 0.0):.1f} | {s.get('maxResTime', 0.0):.1f} | "
                f"{s.get('throughput', 0.0):.2f} |"
            )
        lines.append("")

    lines.append("## Ressources — CPU moyen par conteneur (régime établi)")
    lines.append("")
    lines.append("> Fenêtre mesurée : de `début du JTL + rampUp` jusqu'à `début du JTL + duration` (hors démarrage et génération HTML). Capacité totale machine : `400%` (4 CPU).")
    lines.append("")

    for profile in args.profiles:
        ramp_up, duration = PROFILE_WINDOWS.get(profile, (0, 120))
        window = get_jtl_steady_window(reports_dir / profile / "results.jtl", ramp_up, duration)
        res_stats = parse_docker_stats(reports_dir / profile / "docker-stats.csv", window)
        if not res_stats:
            continue
        total_avg_cpu = sum(p["cpu_avg"] for p in res_stats.values())
        lines.append(f"### Profil `{profile}` (somme moyenne des CPU : **{total_avg_cpu:.2f}%** / 400%)")
        lines.append("")
        lines.append("| Conteneur | CPU moyen % | Pic CPU % | Pic Mémoire |")
        lines.append("|---|---:|---:|---:|")
        for name in sorted(res_stats.keys()):
            p = res_stats[name]
            lines.append(f"| `{name}` | {p['cpu_avg']:.2f}% | {p['cpu_peak']:.2f}% | {p['mem_raw']} |")
        lines.append("")

    lines.append("## Erreurs observées")
    lines.append("")
    any_error = False
    for profile in args.profiles:
        err_counts = parse_jtl_errors(reports_dir / profile / "results.jtl")
        if not err_counts:
            continue
        any_error = True
        lines.append(f"### Profil `{profile}`")
        lines.append("")
        lines.append("| Libellé | Code HTTP | Message | Occurrences |")
        lines.append("|---|---|---|---:|")
        for (label, code, msg), count in err_counts.most_common():
            safe_msg = msg.replace("|", "/")
            lines.append(f"| {label} | `{code}` | {safe_msg} | {count} |")
        lines.append("")

    if not any_error:
        lines.append("Aucune erreur HTTP ou d'assertion enregistrée sur les profils exécutés.")
        lines.append("")

    out_path.write_text("\n".join(lines), encoding="utf-8", newline="\n")
    print(f"Résumé écrit : {out_path}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
