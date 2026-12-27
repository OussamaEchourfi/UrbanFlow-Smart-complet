# UrbanFlow Smart

Application microservices de prévision de la vitesse du trafic routier à court terme (**+5, +10 et +15 min**) sur **50 capteurs PeMSD7**, combinant une interface web **Next.js 15**, des services **Spring Boot 3.4** (**Spring Cloud Gateway + JWT**) et un moteur d'inférence **FastAPI** (**LSTM** et **GCN-LSTM**).

## Prérequis

- **Docker Desktop** (Windows 11, avec Docker Compose v2)
- **JDK 21** et **Maven 3.9+** *(optionnels sur l'hôte : les builds Maven et Node peuvent s'exécuter via Docker)*

## Architecture des services

```text
                    [ Client / Navigateur ]
                               │
             ┌─────────────────┴─────────────────┐
             ▼                                   ▼
   port 3000 (Frontend)               port 8080 (API Gateway)
   ┌──────────────────┐               ┌───────────────────────┐
   │     frontend     │ ── /api/* ──▶ │      api-gateway      │
   │  Next.js (:3000) │               │  Spring Cloud + JWT   │
   └──────────────────┘               └───────────┬───────────┘
                        ┌─────────────────┬───────┴─────────┐
                        ▼                 ▼                 ▼
               ┌─────────────────┐ ┌──────────────┐ ┌──────────────────┐
               │  road-network   │ │ traffic-data │ │ traffic-forecast │
               │  service (:8081)│ │service(:8082)│ │  service (:8083) │
               └────────┬────────┘ └──────┬───────┘ └────┬─────────┬───┘
                        │                 │              │         │
                        ▼                 ▼              ▼         ▼
                      ┌────────────────────────────────────┐ ┌──────────────┐
                      │   PostgreSQL 16 — base urbanflow   │ │ ai-inference │
                      │            port 5432               │ │   (:8000)    │
                      └────────────────────────────────────┘ └──────────────┘
```

| Service | Technologie | Port interne | Port hôte (démo) | Base / Schéma PostgreSQL |
|---|---|---|---|---|
| `frontend` | Next.js 15 / React 19 | `3000` | `${FRONTEND_HOST_PORT:-3000}` | — |
| `api-gateway` | Spring Cloud Gateway 2024.0.3 (JWT HS256) | `8080` | `${GATEWAY_HOST_PORT:-8080}` *(8088 en local si 8080 occupé)* | — |
| `road-network-service` | Spring Boot 3.4.5 / Java 21 | `8081` | *(interne)* | `urbanflow` / `road_network` |
| `traffic-data-service` | Spring Boot 3.4.5 / Java 21 | `8082` | *(interne)* | `urbanflow` / `traffic_data` |
| `traffic-forecast-service` | Spring Boot 3.4.5 / Java 21 | `8083` | *(interne)* | `urbanflow` / `forecast` |
| `ai-inference` | Python 3.13 / FastAPI / Keras | `8000` | *(interne)* | Aucune (modèles en lecture seule) |
| `postgres` | PostgreSQL 16 Alpine | `5432` | *(interne)* | Base `urbanflow` (3 schémas isolés) |

## Démarrage

1. Vérifier ou créer le fichier `.env` à partir de `.env.example` (avec une clé `JWT_SECRET` >= 32 octets) :
   ```powershell
   Copy-Item .env.example .env
   ```
2. **Mode démonstration (recommandé)** — publie **uniquement** le Frontend (`http://localhost:3000`) et l'API Gateway (`http://localhost:8080` ou `GATEWAY_HOST_PORT`) :
   ```powershell
   docker compose up -d
   ```
3. **Mode développement local** — expose également les ports internes (`5432`, `8000`, `8081`, `8082`, `8083`) sur Windows via `docker-compose.dev.yml` *(ne pas utiliser en démonstration)* :
   ```powershell
   docker compose -f docker-compose.yml -f docker-compose.dev.yml up -d
   ```

## Comptes de démonstration (`.env.example`)

- **Administrateur (`ADMIN`)** : `admin` / `admin123`
- **Analyste (`ANALYSTE`)** : `analyste` / `analyste123`

> **Note PostgreSQL :** le script `docker/postgres/init/01-init-schemas.sh` n'est exécuté qu'à la création initiale du volume `pgdata`. Pour le rejouer : `docker compose down -v`.

## Intégration Continue (Jenkins)

Le dépôt inclut une configuration Jenkins complète (JCasC + Job DSL + `Jenkinsfile` déclaratif) dans [jenkins/](jenkins/README.md) :

1. Arrêter la pile locale (`docker compose down`) pour libérer les ressources.
2. Démarrer Jenkins sur `http://localhost:8090` :
   ```powershell
   docker compose --env-file .env -f jenkins/docker-compose.yml -p urbanflow-jenkins up -d --build
   ```
3. Déclencher le job `urbanflow` (tests unitaires Maven/Vitest, construction et démarrage isolé via `docker-compose.ci.yml`, chargement PeMSD7, smoke/E2E, Newman, JMeter profil `ci`, scan de secrets et nettoyage complet).
