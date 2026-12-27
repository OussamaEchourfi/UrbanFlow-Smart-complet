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

mkdir -p tests/reports
TMP_ENV=$(mktemp /tmp/newman-env-XXXXXX.json)
chmod 600 "$TMP_ENV"
trap 'rm -f "$TMP_ENV"' EXIT

jq -n \
  --arg baseUrl "http://api-gateway:8080" \
  --arg adminUser "${GATEWAY_ADMIN_USERNAME}" \
  --arg adminPass "${GATEWAY_ADMIN_PASSWORD}" \
  --arg analystUser "${GATEWAY_ANALYST_USERNAME}" \
  --arg analystPass "${GATEWAY_ANALYST_PASSWORD}" \
  '{
    name: "UrbanFlow CI",
    values: [
      {key: "baseUrl", value: $baseUrl, enabled: true},
      {key: "adminUsername", value: $adminUser, enabled: true},
      {key: "adminPassword", value: $adminPass, enabled: true},
      {key: "analystUsername", value: $analystUser, enabled: true},
      {key: "analystPassword", value: $analystPass, enabled: true}
    ]
  }' > "$TMP_ENV"

newman run tests/postman/UrbanFlow.postman_collection.json \
  -e "$TMP_ENV" \
  --working-dir tests \
  --reporters cli,junit \
  --reporter-junit-export tests/reports/newman-junit.xml \
  --delay-request 50
