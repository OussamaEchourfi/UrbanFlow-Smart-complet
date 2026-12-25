#!/bin/sh
set -e

: "${POSTGRES_DB:?Variable POSTGRES_DB manquante}"
: "${POSTGRES_USER:?Variable POSTGRES_USER manquante}"
: "${ROAD_NETWORK_DB_USER:?Variable ROAD_NETWORK_DB_USER manquante}"
: "${ROAD_NETWORK_DB_PASSWORD:?Variable ROAD_NETWORK_DB_PASSWORD manquante}"
: "${TRAFFIC_DATA_DB_USER:?Variable TRAFFIC_DATA_DB_USER manquante}"
: "${TRAFFIC_DATA_DB_PASSWORD:?Variable TRAFFIC_DATA_DB_PASSWORD manquante}"
: "${FORECAST_DB_USER:?Variable FORECAST_DB_USER manquante}"
: "${FORECAST_DB_PASSWORD:?Variable FORECAST_DB_PASSWORD manquante}"

# Verrouillage du schéma public et de la création de schémas au niveau de la base
psql -v ON_ERROR_STOP=1 --username "$POSTGRES_USER" --dbname "$POSTGRES_DB" \
  -v db_name="$POSTGRES_DB" <<'EOSQL'
REVOKE CREATE ON DATABASE :"db_name" FROM PUBLIC;
REVOKE ALL ON SCHEMA public FROM PUBLIC;
EOSQL

init_service_schema() {
  role_name="$1"
  role_password="$2"
  schema_name="$3"

  psql -v ON_ERROR_STOP=1 --username "$POSTGRES_USER" --dbname "$POSTGRES_DB" \
    -v db_name="$POSTGRES_DB" \
    -v db_user="$role_name" \
    -v db_password="$role_password" \
    -v db_schema="$schema_name" <<'EOSQL'
SELECT format('CREATE ROLE %I WITH LOGIN PASSWORD %L', :'db_user', :'db_password')
WHERE NOT EXISTS (SELECT 1 FROM pg_catalog.pg_roles WHERE rolname = :'db_user')\gexec

SELECT format('ALTER ROLE %I WITH LOGIN PASSWORD %L', :'db_user', :'db_password')
WHERE EXISTS (SELECT 1 FROM pg_catalog.pg_roles WHERE rolname = :'db_user')\gexec

CREATE SCHEMA IF NOT EXISTS :"db_schema" AUTHORIZATION :"db_user";
ALTER SCHEMA :"db_schema" OWNER TO :"db_user";
REVOKE ALL ON SCHEMA :"db_schema" FROM PUBLIC;
GRANT ALL ON SCHEMA :"db_schema" TO :"db_user";
GRANT CONNECT ON DATABASE :"db_name" TO :"db_user";
ALTER ROLE :"db_user" SET search_path = :"db_schema";
EOSQL
}

init_service_schema "$ROAD_NETWORK_DB_USER" "$ROAD_NETWORK_DB_PASSWORD" "road_network"
init_service_schema "$TRAFFIC_DATA_DB_USER" "$TRAFFIC_DATA_DB_PASSWORD" "traffic_data"
init_service_schema "$FORECAST_DB_USER" "$FORECAST_DB_PASSWORD" "forecast"
