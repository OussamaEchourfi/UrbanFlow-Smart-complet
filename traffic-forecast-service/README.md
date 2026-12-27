# UrbanFlow Smart — `traffic-forecast-service`

Microservice d'orchestration **Spring Boot 3.4.5 / Java 21** assurant la prévision de vitesse à court terme (**+5, +10 et +15 minutes**), l'archivage systématique des résultats (`SUCCESS` et `FAILED`), la résilience par disjoncteur **Resilience4j (`2.3.0`)** et l'évaluation **observé / prédit** (`MAE`, `RMSE`).

- **Port** : `8083`
- **Base PostgreSQL** : `urbanflow` — schéma privé `forecast` (rôle `forecast_user`, Flyway V1, `ddl-auto=validate`)
- **Swagger UI / OpenAPI** : `/swagger-ui.html` et `/v3/api-docs`
- **Santé (Actuator)** : `/actuator/health`

---

## Algorithme d'orchestration et convention des horizons

Aucune transaction base de données n'est maintenue ouverte pendant les appels HTTP sortants (`PredictionService` n'est pas `@Transactional` ; seul `PredictionArchiveService` ouvre des transactions courtes pour les écritures).

1. **Vérification du capteur** : `GET {road-network}/api/sensors/{sensorId}` (`404 SENSOR_NOT_FOUND`, `409 SENSOR_INACTIVE`, `503 ROAD_NETWORK_UNAVAILABLE` — aucun archivage).
2. **Instant de référence (`referenceTime`)** :
   - Doit être aligné sur un pas de `5` minutes avec secondes `= 0` (`400 INVALID_REFERENCE_TIME`).
   - S'il est omis, le service lit `maxTimestamp` via `GET {traffic-data}/api/observations/summary` (`404 NO_OBSERVATIONS` si vide).
3. **Fenêtre glissante `(48 x 50)`** : `GET {traffic-data}/api/observations/window?size=48&end={referenceTime}` (`404 NO_OBSERVATIONS`, `409 WINDOW_INCOMPLETE`, `503 TRAFFIC_DATA_UNAVAILABLE` — aucun archivage). La colonne du capteur correspond à son indice dans `sensorIds` (`1..50`).
4. **Inférence IA** : `POST {ai-inference}/predict` avec `{model, window}` (sans `adjacency`).
5. **Convention des horizons (`horizon_minutes = 15`)** :
   - La sortie `(3 x 50)` fournit 3 pas de `5` minutes pour chaque capteur :
     - `step_index = 1` (`minutesAhead = 5`) : `targetTime = referenceTime + 5 min`
     - `step_index = 2` (`minutesAhead = 10`) : `targetTime = referenceTime + 10 min`
     - `step_index = 3` (`minutesAhead = 15`) : `targetTime = referenceTime + 15 min`
6. **Archivage** :
   - Succès -> statut `SUCCESS`, `model_version`, `latency_ms` (modèle), `total_latency_ms` (bout en bout), `requested_by` (`X-Auth-User` ou `anonymous`) et 3 lignes `predicted_value` -> **HTTP `201`**.
   - Échec `ai-inference` -> archivage d'une ligne `prediction` en statut `FAILED` avec `error_code`, puis retour d'un `ErrorResponse` mentionnant l'`id` archivé.

---

## Endpoints REST et codes d'erreur

| Méthode | Chemin | Codes HTTP | Description |
|---|---|---|---|
| `POST` | `/api/predictions` | `201`, `400`, `404`, `409`, `502`, `503` | Lance une prévision (+5, +10, +15 min) et l'archive. |
| `GET` | `/api/predictions` | `200`, `400` | Liste paginée filtrable (`sensorId`, `status`, `modelType`, `from`, `to`), tri `requestedAt DESC`. |
| `GET` | `/api/predictions/{id}` | `200`, `404` | Détail complet d'une prévision et de ses 3 valeurs prédites. |
| `GET` | `/api/predictions/{id}/comparison` | `200`, `404`, `409`, `503` | Compare aux 3 observations réelles et persiste une unique ligne `comparison` (`MAE`, `RMSE`). |

### Codes d'erreur applicatifs principaux
- `400` : `VALIDATION_ERROR`, `INVALID_REFERENCE_TIME`, `INVALID_DATE_RANGE`
- `404` : `SENSOR_NOT_FOUND`, `NO_OBSERVATIONS`, `PREDICTION_NOT_FOUND`
- `409` : `SENSOR_INACTIVE`, `WINDOW_INCOMPLETE`, `PREDICTION_FAILED`, `OBSERVATIONS_MISSING`
- `502` : `AI_BAD_REQUEST` (rejet `422` interne entre Spring et `ai-inference`, archivé `FAILED`)
- `503` : `ROAD_NETWORK_UNAVAILABLE`, `TRAFFIC_DATA_UNAVAILABLE`, `AI_TIMEOUT`, `AI_UNAVAILABLE`, `AI_MODEL_NOT_LOADED`, `CIRCUIT_OPEN`

---

## Résilience (`Resilience4j 2.3.0`)

Configurée sur le bean `InferenceClient` (sans auto-invocation) dans `application.yml` :
- **Timeouts HTTP** : connexion `2 s` ; lecture `5 s` (`road-network`, `traffic-data`) et `10 s` (`ai-inference`).
- **Retry `inference`** : `maxAttempts = 2`, `waitDuration = 300ms`, uniquement sur `InferenceUnavailableException` (connexion refusée, 5xx hors `MODEL_NOT_LOADED`). **`InferenceTimeoutException` est ignorée par le Retry** (un timeout signale un service déjà saturé : le retenter doublerait la charge ; il reste compté comme échec par le `CircuitBreaker`). Ne retente jamais sur `CallNotPermittedException`, `InferenceModelNotLoadedException` ou `InferenceBadRequestException`.
- **CircuitBreaker `inference`** : fenêtre de `5` appels, `minimumNumberOfCalls = 3`, `failureRateThreshold = 50%`, `waitDurationInOpenState = 15s`, `permittedNumberOfCallsInHalfOpenState = 2`, transition automatique `OPEN -> HALF_OPEN` activée.

---

## Variables d'environnement

| Variable | Défaut | Description |
|---|---|---|
| `SERVER_PORT` | `8083` | Port HTTP du service. |
| `DB_HOST` / `DB_PORT` / `DB_NAME` | `localhost` / `5432` / `urbanflow` | Connexion PostgreSQL (`?currentSchema=forecast`). |
| `DB_USER` / `DB_PASSWORD` | `forecast_user` / *(vide)* | Compte PostgreSQL dédié au schéma `forecast`. |
| `ROAD_NETWORK_URL` | `http://localhost:8081` | URL de `road-network-service`. |
| `TRAFFIC_DATA_URL` | `http://localhost:8082` | URL de `traffic-data-service`. |
| `AI_INFERENCE_URL` | `http://localhost:8000` | URL de `ai-inference`. |

---

## Commandes de test

```powershell
# 1. Tests unitaires Maven via Docker
docker run --rm -v "${PWD}/traffic-forecast-service:/app" -v m2cache:/root/.m2 -w /app maven:3.9-eclipse-temurin-21 mvn -B test

# 2. Démarrage Docker Compose
docker compose up -d --build traffic-forecast-service

# 3. Suite E2E + benchmark (10 prévisions par modèle)
docker run --rm --network proj_jeedeeplearning_urbanflow-net -v "${PWD}:/work" -w /work python:3.13-slim sh -c "pip install -q numpy && python scripts/e2e_forecast.py --api http://traffic-forecast-service:8083 --ai http://ai-inference:8000 --bench 10"

# 4. Test automatisé du disjoncteur Resilience4j
powershell -ExecutionPolicy Bypass -File scripts/resilience_forecast.ps1
```
