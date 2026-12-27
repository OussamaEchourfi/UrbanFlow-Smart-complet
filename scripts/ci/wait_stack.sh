#!/usr/bin/env bash
set -euo pipefail

PROJECT_NAME="${COMPOSE_PROJECT_NAME:-urbanflow-ci}"
COMPOSE_ARGS=(-p "$PROJECT_NAME" -f docker-compose.yml -f docker-compose.ci.yml)
MAX_WAIT_SEC=900
INTERVAL_SEC=10

SERVICES=(
  postgres
  ai-inference
  road-network-service
  traffic-data-service
  traffic-forecast-service
  api-gateway
  frontend
)

elapsed=0
while [ "$elapsed" -le "$MAX_WAIT_SEC" ]; do
  all_healthy=1
  summary=""
  for svc in "${SERVICES[@]}"; do
    cid=$(docker compose "${COMPOSE_ARGS[@]}" ps -q "$svc" 2>/dev/null || true)
    if [ -z "$cid" ]; then
      status="missing"
      all_healthy=0
    else
      status=$(docker inspect --format '{{if .State.Health}}{{.State.Health.Status}}{{else}}{{.State.Status}}{{end}}' "$cid" 2>/dev/null || echo "unknown")
      if [ "$status" != "healthy" ]; then
        all_healthy=0
      fi
    fi
    summary="${summary} ${svc}=${status}"
  done

  echo "[wait_stack ${elapsed}s/${MAX_WAIT_SEC}s]${summary}"
  if [ "$all_healthy" -eq 1 ]; then
    echo "Tous les 7 conteneurs de '${PROJECT_NAME}' sont healthy."
    exit 0
  fi

  sleep "$INTERVAL_SEC"
  elapsed=$((elapsed + INTERVAL_SEC))
done

echo "ERREUR : Délai (${MAX_WAIT_SEC}s) dépassé avant que tous les conteneurs soient healthy." >&2
docker compose "${COMPOSE_ARGS[@]}" ps >&2
for svc in "${SERVICES[@]}"; do
  cid=$(docker compose "${COMPOSE_ARGS[@]}" ps -q "$svc" 2>/dev/null || true)
  if [ -n "$cid" ]; then
    status=$(docker inspect --format '{{if .State.Health}}{{.State.Health.Status}}{{else}}{{.State.Status}}{{end}}' "$cid" 2>/dev/null || echo "unknown")
    if [ "$status" != "healthy" ]; then
      echo "--- Logs $svc ($status) ---" >&2
      docker compose "${COMPOSE_ARGS[@]}" logs --tail=50 "$svc" >&2 || true
    fi
  fi
done
exit 1
