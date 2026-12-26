# UrbanFlow Smart — `traffic-data-service`

Microservice **Spring Boot 3.4 / Java 21** dédié à l'import en streaming et à la validation des séries temporelles de vitesses routières **PeMSD7**, à la consultation de l'historique par capteur et à l'extraction de la **fenêtre glissante** `(48 x 50)` utilisée par `traffic-forecast-service`.

- **Port** : `8082`
- **Base PostgreSQL** : `urbanflow` — schéma privé `traffic_data` (rôle `traffic_data_user`, Flyway V1, `ddl-auto=validate`)
- **Vérification des capteurs** : appel HTTP synchrone à `road-network-service` (`GET /api/sensors/{id}`, timeouts `2 s` connexion / `5 s` lecture, propagation `X-Trace-Id`, mise en cache par `sensorId` distinct lors d'un import)
- **Écriture de masse** : `JdbcTemplate` + PostgreSQL `unnest(?::bigint[], ?::timestamptz[], ?::float8[]) ON CONFLICT (sensor_id, timestamp) DO NOTHING` par lots de `5 000` lignes (aucun `saveAll()` Hibernate)
- **Swagger UI / OpenAPI** : `/swagger-ui.html` et `/v3/api-docs`
- **Santé (Actuator)** : `/actuator/health`

---

## Convention d'horodatage synthétique PeMSD7

Le fichier brut `data/PeMSD7_V_228.csv` (`12 672 x 228`, sans en-tête) ne contenant pas de colonne temporelle, la convention de démonstration suivante est appliquée à chaque pas $i \in \{0, \dots, 12\,671\}$ :

$$\text{timestamp}(i) = \texttt{2012-05-01T00:00:00Z} + i \times 5\text{ minutes}$$

sans trous, soit de **`2012-05-01T00:00:00Z`** ($i = 0$) à **`2012-06-13T23:55:00Z`** ($i = 12\,671$), représentant **`633 600` observations** pour les 50 capteurs retenus (`12 672 x 50`).

Dans le notebook d'entraînement (`UrbanFlow_Smart_Colab_GPU executer.ipynb`), le découpage chronologique `70 % / 15 % / 15 %` fait débuter le jeu de test à l'indice **`10771` (base 0)** (`2012-06-07T09:35:00Z`).

---

## Endpoints REST

| Méthode | Chemin | Codes HTTP | Description |
|---|---|---|---|
| `POST` | `/api/data/import` | `201`, `400`, `413`, `415`, `503` | Import multipart (`file`, `format=CSV\|JSON`) en streaming par lots de `5 000` lignes. |
| `GET` | `/api/data/imports` | `200`, `400` | Liste paginée des jobs d'import (`ImportResponse`). |
| `GET` | `/api/data/imports/{id}` | `200`, `404` | Détail d'un job d'import (`IMPORT_NOT_FOUND` si inconnu). |
| `GET` | `/api/data/imports/{id}/rejections` | `200`, `404` | Liste paginée des rejets enregistrés (plafonnés à `max-stored-rejections=1000`). |
| `GET` | `/api/observations/window` | `200`, `400`, `404`, `409` | Fenêtre glissante `size x nSensors` se terminant à `end` (`404 NO_OBSERVATIONS`, `409 WINDOW_INCOMPLETE`). |
| `GET` | `/api/observations/summary` | `200` | Plage temporelle globale (`minTimestamp`, `maxTimestamp`, `sensorCount`, `observationCount`, `stepMinutes`). |
| `GET` | `/api/observations/{sensorId}` | `200`, `400` | Historique paginé d'un capteur entre `from` et `to` inclus, trié par `timestamp` croissant. |

---

## Variables d'environnement et propriétés

| Variable | Défaut | Propriété Spring |
|---|---|---|
| `SERVER_PORT` | `8082` | `server.port` |
| `DB_HOST` / `DB_PORT` / `DB_NAME` | `localhost` / `5432` / `urbanflow` | `spring.datasource.url` |
| `DB_USER` / `DB_PASSWORD` | `traffic_data_user` / *(vide)* | `spring.datasource.*` |
| `ROAD_NETWORK_URL` | `http://localhost:8081` | `urbanflow.road-network.base-url` |
| `TRAFFIC_DATA_STEP_MINUTES` | `5` | `urbanflow.data.step-minutes` |
| `TRAFFIC_DATA_DEFAULT_WINDOW_SIZE` | `48` | `urbanflow.data.default-window-size` |
| `TRAFFIC_DATA_MAX_WINDOW_SIZE` | `288` | `urbanflow.data.max-window-size` |
| `TRAFFIC_DATA_MIN_SPEED_EXCLUSIVE` | `0` | `urbanflow.data.min-speed-exclusive` |
| `TRAFFIC_DATA_MAX_SPEED` | `100` | `urbanflow.data.max-speed` |
| `TRAFFIC_DATA_MAX_STORED_REJECTIONS` | `1000` | `urbanflow.data.max-stored-rejections` |
| `TRAFFIC_DATA_BATCH_SIZE` | `5000` | `urbanflow.data.batch-size` |

---

## Commandes de test et procédure d'import des 633 600 lignes

```powershell
# 1. Tests unitaires et WebMvc via Maven dans Docker
docker run --rm -v "${PWD}/traffic-data-service:/app" -v m2cache:/root/.m2 -w /app maven:3.9-eclipse-temurin-21 mvn -B test

# 2. Démarrage du service
docker compose up -d --build traffic-data-service

# 3. Génération du fichier long data/pemsd7_v50_long.csv (633 600 lignes)
docker run --rm --network proj_jeedeeplearning_urbanflow-net -v "${PWD}:/work" -w /work python:3.13-slim sh -c "pip install -q numpy && python scripts/prepare_pemsd7_import.py --api http://road-network-service:8081"

# 4. Import en streaming via l'API REST
Measure-Command { curl.exe -s -F "file=@data/pemsd7_v50_long.csv" -F "format=CSV" http://localhost:8082/api/data/import }

# 5. Vérification de la première fenêtre de test (48 x 50, tolérance 1e-9)
docker run --rm --network proj_jeedeeplearning_urbanflow-net -v "${PWD}:/work:ro" -w /work python:3.13-slim sh -c "pip install -q numpy && python scripts/verify_traffic_data.py --api http://traffic-data-service:8082"
```
