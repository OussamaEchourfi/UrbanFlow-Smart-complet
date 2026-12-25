# UrbanFlow Smart

Application microservices de prévision de la vitesse du trafic routier à court terme (**+5, +10 et +15 min**) sur **50 capteurs PeMSD7**, combinant des services **Spring Boot 3.4** et un moteur d'inférence **FastAPI** (**LSTM** et **GCN-LSTM**).

## Prérequis

- **Docker Desktop** (Windows 11, avec Docker Compose v2)
- **JDK 21**
- **Apache Maven** (3.9+)

## Architecture des services

```text
                    [ Client / Navigateur ]
                               │
                          port 8080 (seul port publié en démo)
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
| `api-gateway` | Spring Cloud Gateway (JWT) | `8080` *(publié)* | — |
| `road-network-service` | Spring Boot 3.4 / Java 21 | `8081` | `urbanflow` / `road_network` |
| `traffic-data-service` | Spring Boot 3.4 / Java 21 | `8082` | `urbanflow` / `traffic_data` |
| `traffic-forecast-service` | Spring Boot 3.4 / Java 21 | `8083` | `urbanflow` / `forecast` |
| `ai-inference` | Python 3.13 / FastAPI / Keras | `8000` | Aucune (modèles en lecture seule) |
| `frontend` | Interface Web | `3000` | — |
| `postgres` | PostgreSQL 16 Alpine | `5432` | Base `urbanflow` (3 schémas isolés) |

## Démarrage rapide

1. Vérifier ou créer le fichier `.env` à partir du modèle :
   ```powershell
   Copy-Item .env.example .env
   ```
2. Démarrer l'infrastructure en mode développement local (charge automatiquement `docker-compose.override.yml` qui expose `5432` et `8000` sur Windows) :
   ```powershell
   docker compose up -d
   ```
3. Démarrer en mode démonstration finale (sans `docker-compose.override.yml`) :
   ```powershell
   docker compose -f docker-compose.yml up -d
   ```

> **Note PostgreSQL :** le script `docker/postgres/init/01-init-schemas.sh` n'est exécuté qu'à la création initiale du volume `pgdata`. Pour le rejouer : `docker compose down -v`.
