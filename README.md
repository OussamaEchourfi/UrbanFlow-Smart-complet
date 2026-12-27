# UrbanFlow Smart

Plateforme de prévision à court terme du trafic routier (+5, +10, +15 minutes) sur 50 capteurs du jeu de données **PeMSD7**, réalisée par **Oussama Ech-Chourfi** et **Yasser Aboulkacem** (EMSI Marrakech, 5e année, encadrant **M. LACHGAR**).

L'application repose sur une architecture microservices en monorepo orchestrée par Docker Compose : trois microservices métier Spring Boot, une passerelle Spring Cloud Gateway sécurisée par JWT, un microservice d'inférence FastAPI/TensorFlow (modèles `LSTM` et `GCN_LSTM`), une base PostgreSQL 16 (un schéma privé par service) et une interface web Next.js 15.

---

## Aperçu de l'architecture

```mermaid
flowchart LR
    Browser["Navigateur Web"] --> FE["frontend (Next.js 15 :3000)"]
    FE -->|"/api/* (proxy même origine)"| GW["api-gateway (Spring Cloud Gateway :8080)"]
    GW -->|"JWT + X-Auth-* + X-Trace-Id"| RN["road-network-service (:8081)"]
    GW -->|"JWT + X-Auth-* + X-Trace-Id"| TD["traffic-data-service (:8082)"]
    GW -->|"JWT + X-Auth-* + X-Trace-Id"| TF["traffic-forecast-service (:8083)"]
    TD -->|"GET /api/sensors"| RN
    TF -->|"GET /api/sensors/{id}"| RN
    TF -->|"GET /api/observations/window?size=48"| TD
    TF -->|"POST /predict (48x50 -> 3x50)"| AI["ai-inference (FastAPI + TF 2.21 :8000)"]
    RN --> PG[("PostgreSQL 16 :5432<br/>road_network | traffic_data | forecast")]
    TD --> PG
    TF --> PG
```

---

## Prérequis

- **Système** : Windows 11 (PowerShell 5.1+ ou 7+) ou Linux.
- **Docker** : Docker Desktop avec Docker Compose v2 (`>= 2.24`).
- **Ressources Docker recommandées** : **8 Go de RAM** (minimum 7 Go), **4 CPU**, **~15 Go d'espace disque** libre.
- Aucune installation locale de Java, Maven, Node.js ou Python n'est requise sur l'hôte (les scripts utilisent les conteneurs Docker).

---

## Démarrage rapide (3 commandes)

Depuis la racine du dépôt :

```powershell
# 1. Générer .env (secrets aléatoires + détection des ports libres sur l'hôte)
powershell -File scripts/setup_env.ps1

# 2. Construire et démarrer les 7 conteneurs en mode démonstration
powershell -File scripts/demo_start.ps1

# 3. Télécharger PeMSD7, initialiser le graphe (50 capteurs, 456 arêtes) et importer 633 600 observations
powershell -File scripts/bootstrap_data.ps1
```

Contrôle rapide avant démonstration (60 s) et réinitialisation des prévisions :

```powershell
powershell -File scripts/demo_check.ps1
powershell -File scripts/reset_demo.ps1 -Force
```

---

## URLs, ports et comptes de démonstration

| Service / Accès | Port interne | Port hôte (mode démo) | Description |
|---|---:|---:|---|
| `frontend` | `3000` | `FRONTEND_HOST_PORT` (défaut `3000`) | Interface web Next.js 15 |
| `api-gateway` | `8080` | `GATEWAY_HOST_PORT` (défaut `8080` ; ex. `8088` si `8080` occupé) | Point d'entrée API REST unique |
| `road-network-service` | `8081` | *(interne ; `8081` en mode dev)* | Capteurs et graphe routier |
| `traffic-data-service` | `8082` | *(interne ; `8082` en mode dev)* | Séries temporelles et fenêtres `48x50` |
| `traffic-forecast-service` | `8083` | *(interne ; `8083` en mode dev)* | Orchestration, comparaison, archivage |
| `ai-inference` | `8000` | *(interne ; `8000` en mode dev)* | Inférence FastAPI `LSTM` et `GCN_LSTM` |
| `postgres` | `5432` | *(interne ; `POSTGRES_HOST_PORT` en mode dev)* | Base `urbanflow` (3 schémas privés) |

**Comptes de démonstration** (définis dans `.env` — **comptes de démonstration, à ne jamais réutiliser en production**) :
- **Administrateur** (`ADMIN`) : `admin` / `admin123`
- **Analyste** (`ANALYSTE`) : `analyste` / `analyste123`

---

## Ce que l'on voit dans l'interface

- **Tableau de bord** : graphe interactif des 50 capteurs PeMSD7 colorés selon la vitesse observée, voisinage par capteur (dont le capteur isolé `id=43` / `externalId=167`), sélection d'un instant de référence (défaut zone de test : `2012-06-07 13:30 UTC`), lancement de `GCN_LSTM`, `LSTM` ou comparaison des deux modèles face à la référence de persistance (`MAE` / `RMSE`).
- **Historique** : traçabilité des prévisions (`SUCCESS` et `FAILED`), version du modèle (`L48-<sha256>`), latence modèle et latence de bout en bout.
- **Administration** (`ADMIN` uniquement) : suivi des jobs d'import CSV/JSON (`633 600` observations) et détail des rejets.

---

## Arborescence du dépôt

```text
.
├── api-gateway/               # Spring Cloud Gateway (JWT, RBAC, rate limit, CORS, X-Trace-Id)
├── road-network-service/      # Spring Boot 3.4.5 (capteurs, arêtes, matrice d'adjacence)
├── traffic-data-service/      # Spring Boot 3.4.5 (import CSV/JSON, observations, fenêtres)
├── traffic-forecast-service/  # Spring Boot 3.4.5 (orchestration, Resilience4j, comparaison)
├── ai-inference/              # FastAPI + TensorFlow 2.21 / Keras 3.15 (LSTM & GCN_LSTM)
├── frontend/                  # Next.js 15 / React 19 / TypeScript / Tailwind / Recharts / d3-force
├── docker/postgres/           # Initialisation des 3 schémas PostgreSQL et Dockerfile.ci
├── docs/                      # Architecture, scénario de démo, écarts sprints, captures
├── jenkins/                   # Jenkins LTS en Docker (JCasC, Job DSL)
├── scripts/                   # Scripts portables (setup, demo, bootstrap, reset, smoke, perf)
├── tests/                     # Collection Postman/Newman et tests de charge JMeter 5.6.3
├── urbanflow_smart/           # Artefacts d'entraînement DL
├── docker-compose.yml         # Mode démo (Gateway + Frontend publiés)
├── docker-compose.dev.yml     # Mode développement (tous les ports publiés)
├── docker-compose.perf.yml    # Mode tests de charge (limiteur de débit Gateway désactivé)
├── docker-compose.ci.yml      # Mode CI Jenkins (aucun bind mount, aucun port publié)
└── Jenkinsfile                # Pipeline CI déclaratif complet
```

---

## Tests et vérifications

| Type | Couverture vérifiée | Commande |
|---|---|---|
| **Unitaires & Intégration (Maven)** | `api-gateway` (21), `road-network-service` (13), `traffic-data-service` (21), `traffic-forecast-service` (29) = **84 tests** | `docker run --rm -v "${PWD}/<service>:/app" -v m2cache:/root/.m2 -w /app maven:3.9-eclipse-temurin-21 mvn -B test` |
| **Frontend (Vitest)** | **16 tests** (7 fichiers) | `docker run --rm -v "${PWD}/frontend:/app" -w /app node:22-alpine sh -c "npm ci && npm test"` |
| **REST de bout en bout (Newman)** | **68 requêtes / 136 assertions** via la Gateway | `powershell -File scripts/run_rest_tests.ps1` |
| **Smoke & E2E Python** | `smoke_ai_inference.py` (12), `e2e_forecast.py` (16), `smoke_gateway.py` (28 / 29 avec `--with-ratelimit`), `smoke_frontend.py` (8) | Exécutés dans le réseau Docker Compose (voir les `README.md` des services) |
| **Résilience** | Arrêt/reprise `ai-inference`, `AI_UNAVAILABLE`, `CIRCUIT_OPEN`, archivage `FAILED` | `powershell -File scripts/resilience_forecast.ps1` |
| **Charge (JMeter 5.6.3)** | Profils `baseline`, `load`, `stress25`, `stress50` et `ci` | `powershell -File scripts/run_jmeter.ps1` |

---

## CI Jenkins et modes Docker Compose

- **CI Jenkins** : voir [jenkins/README.md](jenkins/README.md) et [Jenkinsfile](Jenkinsfile). Sur le build de référence n°5, Jenkins exécute **236 tests JUnit** (84 Maven + 16 Vitest + 136 Newman), les scripts smoke/E2E, JMeter (`ci`) et le scan de secrets.
- **Modes Compose** :
  - **Démo** (défaut) : `docker compose up -d` (`frontend` + `api-gateway` publiés uniquement).
  - **Développement** : `docker compose -f docker-compose.yml -f docker-compose.dev.yml up -d`.
  - **Tests de charge** : `docker compose -f docker-compose.yml -f docker-compose.perf.yml up -d` (désactive le rate limiting de la Gateway ; ne pas utiliser en démo).
  - **CI** : `docker compose -f docker-compose.yml -f docker-compose.ci.yml` (utilisé par Jenkins).

---

## Résultats clés mesurés

- **Précision des modèles (évaluation DL sur PeMSD7, horizon +5/+10/+15 min)** :
  - Persistance : `MAE = 1.919` | `RMSE = 3.533`
  - `LSTM` (`L=48`) : `MAE = 1.867` | `RMSE = 3.329`
  - `GCN_LSTM` (`L=48`) : `MAE = 1.853` | `RMSE = 3.251`
- **Latences et capacité mesurées (JMeter 5.6.3)** : voir [tests/jmeter/RESULTS.md](tests/jmeter/RESULTS.md) (*machine partagée 4 CPU / 7,69 GiB RAM : valeurs indicatives, non représentatives d'une production*).
- **Optimisation `ai-inference` en CPU** : avec `INFERENCE_MAX_CONCURRENCY=4` et `TF_INTRA_OP_THREADS=1`, le débit à 8 clients passe de `6.13` à `9.93` prédictions/s (voir [ai-inference/README.md](ai-inference/README.md)).

---

## Limites connues

- **Horodatage synthétique** : `PeMSD7_V_228.csv` ne contient pas de timestamps ; la convention `2012-05-01T00:00:00Z + 5 min * i` est appliquée.
- **Unité des vitesses** : exprimée dans l'unité brute du jeu de données (probablement mph).
- **Comparaison ponctuelle** : comparer les modèles sur un seul instant de référence n'est pas statistiquement représentatif.
- **Déploiement mono-instance** : 1 conteneur par service ; limitation de débit en mémoire dans `api-gateway`.
- **Secrets de démonstration** : les comptes `admin` / `analyste` utilisent des mots de passe de démo documentés.
- **Jenkins local** : conteneur Jenkins exécuté en `root` avec accès à `/var/run/docker.sock` (laboratoire local uniquement).

---

## Dépannage

- **Port `8080` déjà occupé** : `setup_env.ps1` bascule automatiquement vers `8088` (ou le port libre suivant) dans `GATEWAY_HOST_PORT`. Sinon, modifier `GATEWAY_HOST_PORT` dans `.env` et relancer `docker compose up -d`.
- **PostgreSQL local sur `5432`** : en mode `dev`, ajuster `POSTGRES_HOST_PORT` dans `.env` (ex. `55432`).
- **Démarrage lent / timeout healthcheck** : relancer `docker compose up -d --wait --wait-timeout 600` (l'échauffement TensorFlow dure ~35 s et concurrence les JVM au premier démarrage).
- **RAM Docker insuffisante (< 7 Go)** : augmenter la mémoire allouée à Docker Desktop (8 Go conseillés).
- **Réinitialisation** : `powershell -File scripts/reset_demo.ps1 -Force` (vide les prévisions, conserve les 633 600 observations) ou `docker compose down -v` (réinitialisation complète de la base).

---

## Documentation complémentaire

- [Architecture détaillée](docs/ARCHITECTURE.md)
- [Écarts par rapport aux Sprints 1 & 2](docs/ECARTS_SPRINTS.md)
- [Scénario de démonstration (8-10 min)](docs/DEMO.md)
- [CI Jenkins](jenkins/README.md)

---

## Crédits et sources

- Projet réalisé à l'**EMSI Marrakech** (5e année) par **Oussama Ech-Chourfi** et **Yasser Aboulkacem**, encadré par **M. LACHGAR**.
- Jeu de données **PeMSD7** issu du dépôt public `STGCN_IJCAI-18` (VeritasYin).
