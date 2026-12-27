#!/usr/bin/env bash
set -euo pipefail
set +x

if [ ! -f .env ]; then
  echo "ERREUR : .env introuvable." >&2
  exit 1
fi

set -a
# shellcheck disable=SC1091
. ./.env
set +a

PROJECT_NAME="${COMPOSE_PROJECT_NAME:-urbanflow-ci}"
COMPOSE_PERF=(-p "$PROJECT_NAME" -f docker-compose.yml -f docker-compose.ci.yml -f docker-compose.perf.yml)

python3 scripts/gen_jmeter_data.py

echo "=== Activation du mode perf sur api-gateway (${PROJECT_NAME}) ==="
docker compose "${COMPOSE_PERF[@]}" up -d --wait api-gateway

TMP_PROPS=$(mktemp /tmp/jmeter-creds-XXXXXX.properties)
chmod 600 "$TMP_PROPS"
trap 'rm -f "$TMP_PROPS"' EXIT

printf 'analystUsername=%s\nanalystPassword=%s\n' \
  "${GATEWAY_ANALYST_USERNAME}" "${GATEWAY_ANALYST_PASSWORD}" > "$TMP_PROPS"

rm -rf tests/jmeter/reports/warmup tests/jmeter/reports/ci
mkdir -p tests/jmeter/reports/warmup tests/jmeter/reports/ci

echo "=== JMeter warmup (1 lecteur / 1 prévisionniste, 20s, rapport jeté) ==="
(
  cd tests/jmeter
  jmeter -n -t UrbanFlow.jmx \
    -q "$TMP_PROPS" \
    -l reports/warmup/results.jtl \
    -j reports/warmup/jmeter.log \
    -Jhost=api-gateway \
    -Jport=8080 \
    -JreaderUsers=1 \
    -JforecastUsers=1 \
    -JrampUp=5 \
    -Jduration=20
)
rm -rf tests/jmeter/reports/warmup

echo "=== Pause de récupération (10s) ==="
sleep 10

echo "=== JMeter profil 'ci' (3 lecteurs / 2 prévisionnistes, rampUp=10s, duration=60s) ==="
(
  cd tests/jmeter
  jmeter -n -t UrbanFlow.jmx \
    -q "$TMP_PROPS" \
    -l reports/ci/results.jtl \
    -e -o reports/ci/html \
    -j reports/ci/jmeter.log \
    -Jhost=api-gateway \
    -Jport=8080 \
    -JreaderUsers=3 \
    -JforecastUsers=2 \
    -JrampUp=10 \
    -Jduration=60
)

set +e
python3 scripts/check_jmeter_thresholds.py --profile ci
rc=$?
set -e

if [ "$rc" -eq 0 ]; then
  exit 0
elif [ "$rc" -eq 1 ]; then
  echo "Seuils JMeter 'ci' dépassés -> code de sortie 10 (UNSTABLE)."
  exit 10
else
  echo "Erreur technique lors de l'évaluation des seuils (code $rc)." >&2
  exit "$rc"
fi
