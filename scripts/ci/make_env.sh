#!/usr/bin/env bash
set -euo pipefail
set +x

if [ ! -f .env.example ]; then
  echo "ERREUR : .env.example introuvable." >&2
  exit 1
fi

cp .env.example .env

gen_hex() {
  openssl rand -hex "$1"
}

set_env_val() {
  local key="$1"
  local val="$2"
  if grep -q "^${key}=" .env; then
    sed -i "s|^${key}=.*|${key}=${val}|" .env
  else
    printf '%s=%s\n' "${key}" "${val}" >> .env
  fi
}

set_env_val "POSTGRES_PASSWORD" "$(gen_hex 16)"
set_env_val "ROAD_NETWORK_DB_PASSWORD" "$(gen_hex 16)"
set_env_val "TRAFFIC_DATA_DB_PASSWORD" "$(gen_hex 16)"
set_env_val "FORECAST_DB_PASSWORD" "$(gen_hex 16)"
set_env_val "JWT_SECRET" "$(gen_hex 32)"
set_env_val "GATEWAY_ADMIN_USERNAME" "admin"
set_env_val "GATEWAY_ADMIN_PASSWORD" "$(gen_hex 16)"
set_env_val "GATEWAY_ANALYST_USERNAME" "analyste"
set_env_val "GATEWAY_ANALYST_PASSWORD" "$(gen_hex 16)"

chmod 600 .env
echo ".env éphémère généré avec secrets aléatoires (droits 600)."
