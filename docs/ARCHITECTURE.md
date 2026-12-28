# Architecture — UrbanFlow Smart

## 1. Composants et responsabilités

| Service | Technologie | Port | Schéma PostgreSQL | Responsabilité |
|---|---|---:|---|---|
| `frontend` | Next.js 15, React 19, TypeScript, Tailwind CSS 3.4 | `3000` | — | Interface utilisateur en français ; proxy `/api/*` vers la Gateway |
| `api-gateway` | Spring Cloud Gateway (WebFlux), Spring Boot 3.4.5 | `8080` | — | Point d'entrée unique, login/JWT HS256, RBAC, rate limiting, CORS, `X-Trace-Id` |
| `road-network-service` | Spring Boot 3.4.5, Java 21, Flyway | `8081` | `road_network` | Référentiel des 50 capteurs, 456 arêtes, voisinage et matrice d'adjacence normalisée |
| `traffic-data-service` | Spring Boot 3.4.5, Java 21, Flyway, Commons CSV | `8082` | `traffic_data` | Import CSV/JSON, validation métier, historique et fenêtres glissantes `48x50` |
| `traffic-forecast-service` | Spring Boot 3.4.5, Java 21, Flyway, Resilience4j | `8083` | `forecast` | Orchestration de prévision, archivage (`SUCCESS`/`FAILED`), calcul `MAE`/`RMSE` |
| `ai-inference` | FastAPI, TensorFlow 2.21.0, Keras 3.15.1 | `8000` | — | Inférence pure (`LSTM`, `GCN_LSTM`), normalisation/dé-normalisation par capteur |
| `rabbitmq` | RabbitMQ 3.12 (`management-alpine`) | `5672` / `15672` | — | Bus d'événements asynchrone (`urbanflow.events` : `data.imported`, `forecast.*`) |
| `postgres` | PostgreSQL 16 (`postgres:16-alpine`) | `5432` | `road_network`, `traffic_data`, `forecast` | Stockage isolé par schéma et rôle dédié |

---

## 2. Déploiement Docker Compose

Tous les conteneurs communiquent sur le réseau bridge `urbanflow-net` :
- **Mode démo** ([docker-compose.yml](../docker-compose.yml)) : seuls `api-gateway` (`GATEWAY_HOST_PORT`) et `frontend` (`FRONTEND_HOST_PORT`) sont publiés sur l'hôte.
- **Mode dev** ([docker-compose.dev.yml](../docker-compose.dev.yml)) : publie également `postgres`, `ai-inference` et les 3 services Spring Boot.
- **Mode perf** ([docker-compose.perf.yml](../docker-compose.perf.yml)) : désactive les limiteurs de débit de `api-gateway` (`RATE_LIMIT_API_PER_MINUTE=0`, `RATE_LIMIT_LOGIN_PER_MINUTE=0`).
- **Mode CI** ([docker-compose.ci.yml](../docker-compose.ci.yml)) : supprime tout bind mount et tout port publié, embarque les scripts SQL via [Dockerfile.ci](../docker/postgres/Dockerfile.ci).

---

## 3. Flux « Obtenir une prévision »

```mermaid
sequenceDiagram
    participant U as Navigateur / Client
    participant GW as api-gateway (:8080)
    participant TF as traffic-forecast-service (:8083)
    participant RN as road-network-service (:8081)
    participant TD as traffic-data-service (:8082)
    participant AI as ai-inference (:8000)
    participant PG as PostgreSQL (forecast)

    U->>GW: POST /api/predictions (Bearer JWT)
    GW->>GW: Valide JWT, pose X-Auth-User, X-Auth-Role, X-Trace-Id
    GW->>TF: POST /api/predictions
    TF->>RN: GET /api/sensors/{sensorId} (timeout 5s)
    RN-->>TF: 200 SensorResponse
    TF->>TD: GET /api/observations/window?size=48&end=referenceTime (timeout 5s)
    TD-->>TF: 200 WindowResponse (48x50 vitesses brutes)
    TF->>AI: POST /predict {model, window} (timeout 10s, sans retry sur timeout)
    AI-->>TF: 200 {modelVersion, predictions[3][50], latencyMs}
    TF->>PG: Transaction courte : INSERT prediction + 3 predicted_value
    TF-->>GW: 201 PredictionResponse
    GW-->>U: 201 PredictionResponse
```

---

## 4. Contrats d'inférence (`ai-inference`)

- **Entrée** : `window` de forme `(48, 50)` en vitesses brutes (ordre des capteurs = `sensor_indices_pems228` de `meta.json`).
- **Prétraitement** : normalisation par capteur `(v - mean) / std` à l'aide de `scaler.npz` (en `float32` ; `std < 1e-8` remplacé par `1.0`).
- **Sortie** : tenseur `(1, 3, 50)` dé-normalisé par `y * std + mean` ; index `0, 1, 2` = horizons `+5, +10, +15` minutes.
- **Couche personnalisée** : `GraphConv` enregistrée avant `keras.saving.load_model` avec la matrice d'adjacence normalisée embarquée dans la configuration du modèle `gcn_lstm_L48.keras`.

---

## 5. Schémas PostgreSQL (migrations Flyway)

- **Schéma `road_network`** ([V1__init.sql](../road-network-service/src/main/resources/db/migration/V1__init.sql)) :
  - `sensor` (`id`, `external_id` UNIQUE, `name`, `display_x`, `display_y`, `active`)
  - `edge` (`id`, `source_id`, `target_id`, `distance >= 0`, `weight` dans `(0, 1]`, `UNIQUE(source_id, target_id)`, `CHECK(source_id <> target_id)`)
- **Schéma `traffic_data`** ([V1__init.sql](../traffic-data-service/src/main/resources/db/migration/V1__init.sql)) :
  - `import_job` (`id`, `file_name`, `format`, `status`, `total_rows`, `imported_rows`, `rejected_rows`, `started_at`, `finished_at`)
  - `observation` (`id`, `import_job_id`, `sensor_id`, `timestamp`, `speed >= 0`, `UNIQUE(sensor_id, timestamp)`)
  - `import_rejection` (`id`, `import_job_id`, `line_number`, `reason`)
- **Schéma `forecast`** ([V1__init.sql](../traffic-forecast-service/src/main/resources/db/migration/V1__init.sql)) :
  - `prediction` (`id`, `sensor_id`, `model_type`, `model_version`, `horizon_minutes`, `reference_time`, `requested_at`, `latency_ms`, `total_latency_ms`, `status`, `error_code`, `requested_by`)
  - `predicted_value` (`id`, `prediction_id`, `step_index`, `target_time`, `speed`, `UNIQUE(prediction_id, step_index)`)
  - `comparison` (`id`, `prediction_id` UNIQUE, `mae`, `rmse`, `nb_points`, `computed_at`)

*(Aucune clé étrangère inter-schémas : chaque rôle DB n'a de droits que sur son propre schéma.)*

---

## 6. Sécurité (`api-gateway`)

- **Authentification** : `POST /api/auth/login` émet un JWT signé **HS256** (`iss = "urbanflow-gateway"`, `sub`, `role`, `iat`, `exp`) ; mots de passe hachés via `BCryptPasswordEncoder` au démarrage.
- **Autorisation** :
  - Public : `POST /api/auth/login`, `OPTIONS /**`, `GET /actuator/health`.
  - `ADMIN` uniquement : mutations sur `/api/sensors/**`, `/api/edges/**`, `POST /api/graph/import`, et tout `/api/data/**`.
  - `ANALYSTE` ou `ADMIN` : `GET` sur capteurs/graphe/observations, tout `/api/predictions/**`, `GET /api/auth/me`.
- **Anti-usurpation** : `IdentityHeadersGlobalFilter` supprime systématiquement `X-Auth-User` et `X-Auth-Role` entrants avant de les réinjecter depuis le JWT validé.
- **Limitation de débit** : en mémoire (`600 req/min` par utilisateur/IP pour l'API, `10 req/min` par IP pour `/api/auth/login` -> `429 RATE_LIMITED` + `Retry-After`).

---

## 7. Résilience et performances

- **Timeouts (`traffic-forecast-service`)** : connexion `2 s`, lecture `5 s` (`road-network`, `traffic-data`) et `10 s` (`ai-inference`).
- **Retry & Circuit Breaker (Resilience4j)** :
  - Retry `inference` : `max-attempts: 2` (1 nouvelle tentative) uniquement sur `InferenceUnavailableException` ; `InferenceTimeoutException` est **ignorée** par le retry pour ne pas doubler la charge d'un service saturé.
  - Circuit Breaker : fenêtre glissante de `5` appels, ouverture à `50 %` d'échecs, attente `15 s` en état ouvert (`503 CIRCUIT_OPEN`).
  - Tout échec d'appel IA est archivé en base (`status = 'FAILED'`, `error_code`).
- **Concurrence `ai-inference`** : `INFERENCE_MAX_CONCURRENCY=4` (sémaphore borné, file d'attente sans rejet) et `TF_INTRA_OP_THREADS=1` (débit à 8 clients mesuré de `6.13` à `9.93` prédictions/s).

---

## 8. Conventions

- **Horodatage synthétique** : `timestamp(i) = 2012-05-01T00:00:00Z + 5 min * i` (12 672 pas = 44 jours jusqu'au `2012-06-13T23:55:00Z`). Début de la zone de test : indice `10771` (`2012-06-07T09:35:00Z`) ; instant de référence par défaut dans l'interface : `2012-06-07T13:30:00Z` (indice `10818`).
- **Identifiants capteurs** : les 50 capteurs ont des `id` séquentiels `1..50` ordonnés par `externalId` croissant (identique à `sensor_indices_pems228`).
