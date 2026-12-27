#!/usr/bin/env bash
set -euo pipefail
set +x

if [ ! -f .env ]; then
  echo "ERREUR : .env introuvable pour le scan de secrets." >&2
  exit 1
fi

SECRET_FILE=$(mktemp /tmp/ci-secrets-XXXXXX.txt)
chmod 600 "$SECRET_FILE"
trap 'rm -f "$SECRET_FILE"' EXIT

for key in \
  POSTGRES_PASSWORD \
  ROAD_NETWORK_DB_PASSWORD \
  TRAFFIC_DATA_DB_PASSWORD \
  FORECAST_DB_PASSWORD \
  JWT_SECRET \
  GATEWAY_ADMIN_PASSWORD \
  GATEWAY_ANALYST_PASSWORD \
  JENKINS_ADMIN_PASSWORD \
  GITHUB_TOKEN
do
  val=$(grep -E "^${key}=" .env | head -n1 | cut -d= -f2- || true)
  if [ -n "$val" ] && [ "${#val}" -ge 6 ] && [[ "$val" != REPLACE_ME* ]]; then
    printf '%s\n' "$val" >> "$SECRET_FILE"
  fi
done

TARGET_FILES=()
for dir in tests/reports tests/jmeter/reports reports frontend/reports; do
  if [ -d "$dir" ]; then
    while IFS= read -r -d '' f; do
      TARGET_FILES+=("$f")
    done < <(find "$dir" -type f -print0)
  fi
done

# Ajouter tout fichier produit par le build (.xml/.html/.log/.txt/.jtl/.csv/.json) hors sources/caches
while IFS= read -r -d '' f; do
  case "$f" in
    ./tests/reports/*|./tests/jmeter/reports/*|./reports/*|./frontend/reports/*)
      continue ;;
  esac
  TARGET_FILES+=("$f")
done < <(find . -maxdepth 4 \
  \( -path './.git' -o -path '*/node_modules' -o -path '*/.next' -o -path '*/target' -o -path './data' -o -path './urbanflow_smart' -o -path './ai-inference/models' \) -prune \
  -o -type f \( -name '*.xml' -o -name '*.html' -o -name '*.log' -o -name '*.txt' -o -name '*.jtl' \) -print0)

# Ajouter les rapports surefire XML
while IFS= read -r -d '' f; do
  TARGET_FILES+=("$f")
done < <(find . -path '*/target/surefire-reports/*.xml' -type f -print0)

file_count=${#TARGET_FILES[@]}
leaked=0

if [ -s "$SECRET_FILE" ] && [ "$file_count" -gt 0 ]; then
  for f in "${TARGET_FILES[@]}"; do
    if grep -qF -f "$SECRET_FILE" "$f"; then
      echo "FUITE DE SECRET DÉTECTÉE dans : $f" >&2
      leaked=1
    fi
  done
fi

# Vérification supplémentaire des jetons JWT signés (eyJ...) dans les rapports et logs
for f in "${TARGET_FILES[@]}"; do
  if grep -qE 'eyJ[A-Za-z0-9_-]{10,}\.[A-Za-z0-9_-]{10,}\.[A-Za-z0-9_-]{10,}' "$f"; then
    echo "JETON JWT DÉTECTÉ dans : $f" >&2
    leaked=1
  fi
done

if [ "$leaked" -ne 0 ]; then
  echo "Scan des secrets ÉCHOUÉ ($file_count fichiers examinés)." >&2
  exit 1
fi

echo "Scan des secrets OK : 0 occurrence ($file_count fichiers examinés)."
