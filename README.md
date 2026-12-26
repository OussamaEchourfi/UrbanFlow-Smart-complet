# UrbanFlow Smart

Application microservices de prévision de la vitesse du trafic routier à court terme (**+5, +10 et +15 min**) sur **50 capteurs PeMSD7**, combinant des services **Spring Boot 3.4** (**Spring Cloud Gateway + JWT**) et un moteur d'inférence **FastAPI** (**LSTM** et **GCN-LSTM**).

## Prérequis

- **Docker Desktop** (Windows 11, avec Docker Compose v2)
- **JDK 21** *(optionnel sur l'hôte : les builds Maven peuvent s'exécuter via Docker)*
- **Apache Maven** (3.9+)

## Architecture des services

```text
                    [ Client / Navigateur ]
                               │
                          port 8080 (seul port publié en mode démo)
                               ▼
                   ┌───────────────────────┐
                   │      api-gateway      │  Spring Cloud Gateway + JWT (:8080)
                   └───────────┬───────────┘
         ┌──────────────┬──────┴───────┬──────────────────────┐
         ▼              ▼              ▼                      ▼
┌─────────────────┐ ┌──────────────┐ ┌──────────────────┐ ┌──────────┐
│  road-network   │ │ traffic-data │ │ traffic-forecast │ │ frontend │
│  service (:8081)│ │service(:8082)│ │  service (:8083) │ │  (:3000) │
└────────┬────────┘ └──────┬───────┘ └────┬─────────┬───┘ └──────────┘
         │                 │              │         │
         │ schéma          │ schéma       │ schéma  │ HTTP (:8000)
         │ road_network    │ traffic_data │ forecast▼
         ▼                 ▼              ▼   ┌──────────────┐
       ┌────────────────────────────────────┐ │ ai-inference │
       │   PostgreSQL 16 — base urbanflow   │ │   FastAPI    │
       │            port 5432               │ │   (:8000)    │
       └────────────────────────────────────┘ └──────────────┘
```

| Service | Technologie | Port interne | Base / Schéma PostgreSQL |
|---|---|---|---|
| `api-gateway` | Spring Cloud Gateway 2024.0.3 (JWT HS256) | `8080` *(seul port publié en démo)* | — |
| `road-network-service` | Spring Boot 3.4.5 / Java 21 | `8081` | `urbanflow` / `road_network` |
| `traffic-data-service` | Spring Boot 3.4.5 / Java 21 | `8082` | `urbanflow` / `traffic_data` |
| `traffic-forecast-service` | Spring Boot 3.4.5 / Java 21 | `8083` | `urbanflow` / `forecast` |
| `ai-inference` | Python 3.13 / FastAPI / Keras | `8000` | Aucune (modèles en lecture seule) |
| `frontend` | Interface Web | `3000` | — |
| `postgres` | PostgreSQL 16 Alpine | `5432` | Base `urbanflow` (3 schémas isolés) |

## Démarrage

1. Vérifier ou créer le fichier `.env` à partir de `.env.example` (en définissant une clé `JWT_SECRET` d'au moins 32 octets) :
   ```powershell
   Copy-Item .env.example .env
   ```
2. **Mode démonstration (recommandé)** — publie **uniquement** l'API Gateway sur `localhost:${GATEWAY_HOST_PORT:-8080}` (tous les microservices aval et PostgreSQL restent isolés dans `urbanflow-net`) :
   ```powershell
   docker compose up -d
   ```
3. **Mode développement local** — expose également les ports internes (`5432`, `8000`, `8081`, `8082`, `8083`) sur Windows via `docker-compose.dev.yml` *(ne pas utiliser en démonstration)* :
   ```powershell
   docker compose -f docker-compose.yml -f docker-compose.dev.yml up -d
   ```

> **Note PostgreSQL :** le script `docker/postgres/init/01-init-schemas.sh` n'est exécuté qu'à la création initiale du volume `pgdata`. Pour le rejouer : `docker compose down -v`.
