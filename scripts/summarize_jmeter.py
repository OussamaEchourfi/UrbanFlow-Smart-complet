#!/usr/bin/env python3
"""
Génère tests/jmeter/RESULTS.md à partir des statistics.json, docker-stats.csv et results.jtl
des profils exécutés. Ne contient aucun secret.
"""

import argparse
import csv
import datetime as dt
import json
import pathlib
import re
from collections import Counter


def parse_mem_mib(mem_str: str) -> float:
    # Ex: "512.4MiB / 7.65GiB"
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


def parse_docker_stats(csv_path: pathlib.Path):
    peaks = {}
    if not csv_path.exists():
        return peaks
    with csv_path.open("r", encoding="utf-8", errors="replace") as f:
        reader = csv.reader(f)
        for row in reader:
            if len(row) < 4 or row[0].lstrip("\ufeff") == "timestamp" or row[1].strip() == "name":
                continue
            _, name, cpu_str, mem_str = row[0], row[1].strip(), row[2].strip(), row[3].strip()
            try:
                cpu = float(cpu_str.rstrip("%"))
            except ValueError:
                cpu = 0.0
            mem_mib = parse_mem_mib(mem_str)
            cur = peaks.get(name, {"cpu": 0.0, "mem_mib": 0.0, "mem_raw": mem_str})
            if cpu > cur["cpu"]:
                cur["cpu"] = cpu
            if mem_mib > cur["mem_mib"]:
                cur["mem_mib"] = mem_mib
                cur["mem_raw"] = mem_str.split("/")[0].strip()
            peaks[name] = cur
    return peaks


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

    lines.append("## Ressources (pics CPU / mémoire par conteneur)")
    lines.append("")
    for profile in args.profiles:
        peaks = parse_docker_stats(reports_dir / profile / "docker-stats.csv")
        if not peaks:
            continue
        lines.append(f"### Profil `{profile}`")
        lines.append("")
        lines.append("| Conteneur | Pic CPU % | Pic Mémoire |")
        lines.append("|---|---:|---:|")
        for name in sorted(peaks.keys()):
            p = peaks[name]
            lines.append(f"| `{name}` | {p['cpu']:.2f}% | {p['mem_raw']} |")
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
