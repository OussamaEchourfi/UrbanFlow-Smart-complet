<div align="center">
  <img src="capteur/LOGO%20URBAINFLOW.png" alt="UrbanFlow Smart Logo" width="220" />
  <h1>UrbanFlow Smart</h1>
  <p><strong>Plateforme microservices de prévision à court terme du trafic routier (+5, +10, +15 min) par réseaux de graphes (GCN-LSTM)</strong></p>

  ![Java](https://img.shields.io/badge/Java-21-orange?logo=openjdk)
  ![Spring Boot](https://img.shields.io/badge/Spring%20Boot-3.4.5-6DB33F?logo=springboot)
  ![Next.js](https://img.shields.io/badge/Next.js-15-black?logo=nextdotjs)
  ![FastAPI](https://img.shields.io/badge/FastAPI-Python%203.13-009688?logo=fastapi)
  ![TensorFlow](https://img.shields.io/badge/TensorFlow-2.21-FF6F00?logo=tensorflow)
  ![PostgreSQL](https://img.shields.io/badge/PostgreSQL-16-4169E1?logo=postgresql)
  ![Docker](https://img.shields.io/badge/Docker-Compose-2496ED?logo=docker)
  ![Jenkins](https://img.shields.io/badge/CI-Jenkins%20LTS-D24939?logo=jenkins)
</div>

---

## Table des matières

- [1. À propos d'UrbanFlow Smart](#1-à-propos-durbanflow-smart)
- [2. Fonctionnalités principales](#2-fonctionnalités-principales)
- [3. Architecture logicielle](#3-architecture-logicielle)
- [4. Vidéo de démonstration & captures d'écran](#4-vidéo-de-démonstration--captures-décran)
- [5. Partie Deep Learning (`LSTM` & `GCN_LSTM`)](#5-partie-deep-learning-lstm--gcn_lstm)
- [6. Démarrage rapide (3 commandes)](#6-démarrage-rapide-3-commandes)
- [6. Tests & CI/CD Jenkins](#6-tests--cicd-jenkins)
- [7. Résultats mesurés & limites](#7-résultats-mesurés--limites)
- [8. Structure du dépôt & documentation](#8-structure-du-dépôt--documentation)
- [9. Dépannage](#9-dépannage)
- [10. Auteurs & crédits](#10-auteurs--crédits)

---

## 1. À propos d'UrbanFlow Smart

**UrbanFlow Smart** est une application complète de prévision à court terme de la vitesse du trafic routier (+5, +10 et +15 minutes) sur un sous-réseau de **50 capteurs** issu du jeu de données **PeMSD7**, réalisée à l'**EMSI Marrakech** (5e année) par **Oussama Ech-Chourfi** et **Yasser Aboulkacem**, sous l'encadrement de **M. LACHGAR**.

Le système combine une architecture microservices en monorepo orchestrée par **Docker Compose** (passerelle **Spring Cloud Gateway**, trois microservices **Spring Boot 3.4.5**, base **PostgreSQL 16** à schémas privés isolés, interface **Next.js 15**) et un microservice dédié d'inférence Deep Learning (**FastAPI + TensorFlow 2.21 / Keras 3.15**).

---

## 2. Fonctionnalités principales

- **Graphe routier interactif** : visualisation des 50 capteurs PeMSD7 et de leurs 456 arêtes pondérées par noyau gaussien (incluant le capteur isolé `id=43` / `externalId=167`), colorés selon la vitesse observée.
- **Prévision multi-horizons (+5, +10, +15 min)** : exécution des modèles **`GCN_LSTM`** et **`LSTM`** (`L=48`, 4 heures d'historique) et comparaison directe face à la baseline **Persistance** (`MAE` et `RMSE`).
- **Sécurité & contrôle d'accès** : authentification **JWT HS256**, rôles `ADMIN` et `ANALYSTE`, limitation de débit en mémoire, en-têtes `X-Auth-User` / `X-Auth-Role` anti-usurpation et traçabilité `X-Trace-Id`.
- **Résilience & observabilité** : timeouts calibrés, retry sélectif (sans nouvelle tentative sur timeout), Circuit Breaker **Resilience4j** et archivage complet des prévisions (`SUCCESS` et `FAILED`).
- **Assurance qualité & CI/CD** : tests unitaires Maven & Vitest, suite REST **Postman/Newman** (136 assertions), tests de charge **JMeter 5.6.3** et pipeline déclaratif **Jenkins**.

---

## 3. Architecture logicielle

<div align="center">
<img width="2688" height="1512" alt="Software Architecture" src="https://github.com/user-attachments/assets/4917c9d2-e70a-4038-a928-160fa3ac4a04" />
</div>

### Flux d'appels inter-services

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
    TD -.->|"AMQP: data.imported"| MQ(["RabbitMQ (:5672 / :15672)<br/>urbanflow.events"])
    TF <-.->|"AMQP: forecast.* & data.*"| MQ
    RN --> PG[("PostgreSQL 16 :5432<br/>road_network | traffic_data | forecast")]
    TD --> PG
    TF --> PG
```

| Service | Port interne | Port hôte (démo) | Rôle |
|---|---:|---:|---|
| `frontend` | `3000` | `FRONTEND_HOST_PORT` (`3000`) | Interface web Next.js 15 / React 19 |
| `api-gateway` | `8080` | `GATEWAY_HOST_PORT` (`8080` / `8088`) | Point d'entrée unique, JWT, RBAC, rate limit |
| `road-network-service` | `8081` | *(interne ; `8081` en dev)* | 50 capteurs, 456 arêtes, matrice d'adjacence (`road_network`) |
| `traffic-data-service` | `8082` | *(interne ; `8082` en dev)* | Import CSV/JSON, 633 600 observations, fenêtres `48x50` (`traffic_data`) |
| `traffic-forecast-service` | `8083` | *(interne ; `8083` en dev)* | Orchestration, Resilience4j, comparaison, archivage (`forecast`) |
| `ai-inference` | `8000` | *(interne ; `8000` en dev)* | Inférence FastAPI `LSTM` & `GCN_LSTM` |
| `postgres` | `5432` | *(interne ; `55432` en dev)* | Base `urbanflow` (3 schémas privés) |

---

## 4. Vidéo de démonstration & captures d'écran


### Interface Web (Next.js 15)

| Connexion (`/login`) | Tableau de bord — Graphe des 50 capteurs |
|---|---|
| ![Connexion](capteur/images/login.png) | ![Graphe des 50 capteurs](capteur/images/1.png) |

| Prévision `GCN_LSTM` (+5/+10/+15 min) | Sélection capteur & instant de référence |
|---|---|
| ![Prévision GCN_LSTM](capteur/images/2.png) | ![Sélection capteur](capteur/images/3.png) |

| Comparaison `GCN_LSTM` vs `LSTM` vs Persistance | Historique des prévisions (`/history`) |
|---|---|
| ![Comparaison modèles](capteur/images/4.png) | ![Historique](capteur/images/5.png) |

| Trafic & Itinéraire (`/traffic`) | Administration (`/admin` — Imports CSV) |
|---|---|
| ![Trafic et Itinéraire](capteur/images/Trafic%20.png) | ![Administration](capteur/images/admin.png) |

### Documentation API (Swagger / OpenAPI)

| `ai-inference` (FastAPI) | `road-network-service` |
|---|---|
| ![Swagger ai-inference](capteur/ai-inference.png) | ![Swagger road-network-service](capteur/road-network-service.png) |

| `traffic-data-service` | `traffic-forecast-service` |
|---|---|
| ![Swagger traffic-data-service](capteur/traffic-data-service.png) | ![Swagger traffic-forecast-service](capteur/traffic-forecast-service.png) |

### Pipeline CI/CD Jenkins

| Vue Pipeline Graph (`#7 / Stages`) | Historique Stage View (`#1` à `#7`, 236 tests) |
|---|---|
| ![Jenkins Pipeline Graph](capteur/jenkins-pipeline-graph.png) | ![Jenkins Stage View](capteur/jenkins-stage-view-historique.png) |

---
### Enregistrement vidéo complet



https://github.com/user-attachments/assets/a2b3932a-7493-482e-a338-949e9941bdcf


---

## 5. Partie Deep Learning (`LSTM` & `GCN_LSTM`)

L'entraînement des modèles repose sur le jeu de données **PeMSD7** (50 capteurs sélectionnés, fenêtre d'entrée `L=48` pas de 5 min = 4 h, prévision multi-horizons `+5`, `+10`, `+15` min) :

- **Graphe routier** : matrice d'adjacence symétrique normalisée $D^{-1/2}(A+I)D^{-1/2}$ construite par noyau gaussien ($\sigma = 3162.28$, $\epsilon = 0.5$, 456 arêtes orientées).
- **Architectures comparées** : `LSTM` temporel pur vs `GCN_LSTM` intégrant une couche personnalisée `GraphConv` (`TensorFlow 2.21.0` / `Keras 3.15.1`).
- **Résultats sur le jeu de test** : `GCN_LSTM` (`MAE = 1.853` / `RMSE = 3.251`) surpasse `LSTM` (`1.867` / `3.329`) et la persistance (`1.919` / `3.533`).

| Exploration PeMSD7 & matrice d'adjacence (50×50) | Effet de la longueur de séquence `L` & ablation |
|---|---|
| ![Exploration PeMSD7](capteur/screen%20deep%20learning/cell6_1.png) | ![Ablation L](capteur/screen%20deep%20learning/cell22_2.png) |

| Courbes d'apprentissage, MAE par horizon & par capteur | Prévision à +15 min sur le capteur 33 (jeu de test) |
|---|---|
| ![Courbes et horizons](capteur/screen%20deep%20learning/cell24_3.png) | ![Capteur 33](capteur/screen%20deep%20learning/cell26_4.png) |

---

## 6. Démarrage rapide (3 commandes)

### Prérequis
- **OS** : Windows 11 (PowerShell 5.1+ ou 7+) ou Linux.
- **Docker** : Docker Desktop avec Docker Compose v2 (`>= 2.24`), **8 Go de RAM** (min. 7 Go), **4 CPU**, **~15 Go de disque**.
- Aucun JDK, Maven, Node.js ou Python local requis (tout s'exécute via Docker).

### Lancement en mode démonstration

```powershell
# 1. Générer .env (secrets aléatoires + détection automatique des ports libres)
powershell -File scripts/setup_env.ps1

# 2. Construire et démarrer les 7 conteneurs
powershell -File scripts/demo_start.ps1

# 3. Télécharger PeMSD7, initialiser le graphe (50 capteurs, 456 arêtes) et importer 633 600 observations
powershell -File scripts/bootstrap_data.ps1
```

Contrôle avant présentation (60 s) et réinitialisation de l'historique :

```powershell
powershell -File scripts/demo_check.ps1
powershell -File scripts/reset_demo.ps1 -Force
```

**Comptes de démonstration** (définis dans `.env` — **à ne jamais réutiliser en production**) :
- **Administrateur** (`ADMIN`) : `admin` / `admin123`
- **Analyste** (`ANALYSTE`) : `analyste` / `analyste123`

### Modes Docker Compose
- **Démo** (défaut) : `docker compose up -d` (`frontend` + `api-gateway` publiés uniquement).
- **Développement** : `docker compose -f docker-compose.yml -f docker-compose.dev.yml up -d` (publie aussi Swagger UI sur `8000`, `8081`, `8082`, `8083` et PostgreSQL).
- **Tests de charge** : `docker compose -f docker-compose.yml -f docker-compose.perf.yml up -d` (désactive le rate limiting de la Gateway ; ne pas utiliser en démo).
- **CI** : `docker compose -f docker-compose.yml -f docker-compose.ci.yml` (utilisé par Jenkins).

---

## 6. Tests & CI/CD Jenkins

| Type | Couverture vérifiée | Commande |
|---|---|---|
| **Unitaires & Intégration (Maven)** | `api-gateway` (21), `road-network-service` (13), `traffic-data-service` (21), `traffic-forecast-service` (29) = **84 tests** | `docker run --rm -v "${PWD}/<service>:/app" -v m2cache:/root/.m2 -w /app maven:3.9-eclipse-temurin-21 mvn -B test` |
| **Frontend (Vitest)** | **16 tests** (7 fichiers) | `docker run --rm -v "${PWD}/frontend:/app" -w /app node:22-alpine sh -c "npm ci && npm test"` |
| **REST de bout en bout (Newman)** | **68 requêtes / 136 assertions** via la Gateway | `powershell -File scripts/run_rest_tests.ps1` |
| **Smoke & E2E Python** | `smoke_ai_inference.py` (12), `e2e_forecast.py` (16), `smoke_gateway.py` (28 / 29 avec `--with-ratelimit`), `smoke_frontend.py` (8) | Exécutés dans le réseau Docker Compose (voir les `README.md` des services) |
| **Résilience** | Arrêt/reprise `ai-inference`, `AI_UNAVAILABLE`, `CIRCUIT_OPEN`, archivage `FAILED` | `powershell -File scripts/resilience_forecast.ps1` |
| **Charge (JMeter 5.6.3)** | Profils `baseline`, `load`, `stress25`, `stress50` et `ci` | `powershell -File scripts/run_jmeter.ps1` |
| **CI Jenkins** | **236 tests JUnit** (84 + 16 + 136), smoke/E2E, JMeter `ci`, scan de secrets | Voir [jenkins/README.md](jenkins/README.md) et [Jenkinsfile](Jenkinsfile) |

---

## 7. Résultats mesurés & limites

### Précision des modèles (PeMSD7, horizons +5/+10/+15 min)
- **Persistance** : `MAE = 1.919` | `RMSE = 3.533`
- **`LSTM` (`L=48`)** : `MAE = 1.867` | `RMSE = 3.329`
- **`GCN_LSTM` (`L=48`)** : `MAE = 1.853` | `RMSE = 3.251`

### Performances & optimisation CPU
- **Inférence CPU (`ai-inference`)** : avec `INFERENCE_MAX_CONCURRENCY=4` et `TF_INTRA_OP_THREADS=1`, le débit à 8 clients passe de `6.13` à `9.93` prédictions/s ([ai-inference/README.md](ai-inference/README.md)).
- **Campagne JMeter 5.6.3** : résultats détaillés dans [tests/jmeter/RESULTS.md](tests/jmeter/RESULTS.md) (*machine partagée 4 CPU / 7,69 GiB RAM : valeurs indicatives, non représentatives d'une production*).

### Limites connues
- **Horodatage synthétique** : `PeMSD7_V_228.csv` ne contient pas de timestamps ; convention `2012-05-01T00:00:00Z + 5 min * i`.
- **Unité des vitesses** : unité brute du jeu de données (probablement mph).
- **Comparaison ponctuelle** : comparer les modèles sur un seul instant de référence n'est pas statistiquement représentatif.
- **Déploiement mono-instance** : 1 conteneur par service ; limitation de débit en mémoire dans `api-gateway`.
- **Jenkins local** : conteneur exécuté en `root` avec accès à `/var/run/docker.sock` (laboratoire local uniquement).

---

## 8. Structure du dépôt & documentation

```text
.
├── api-gateway/               # Spring Cloud Gateway (JWT, RBAC, rate limit, CORS, X-Trace-Id)
├── road-network-service/      # Spring Boot 3.4.5 (capteurs, arêtes, matrice d'adjacence)
├── traffic-data-service/      # Spring Boot 3.4.5 (import CSV/JSON, observations, fenêtres)
├── traffic-forecast-service/  # Spring Boot 3.4.5 (orchestration, Resilience4j, comparaison)
├── ai-inference/              # FastAPI + TensorFlow 2.21 / Keras 3.15 (LSTM & GCN_LSTM)
├── frontend/                  # Next.js 15 / React 19 / TypeScript / Tailwind / Recharts / d3-force
├── capteur/                   # Logo, schéma d'architecture, captures Swagger/Jenkins et vidéo démo
├── docker/postgres/           # Initialisation des 3 schémas PostgreSQL et Dockerfile.ci
├── docs/                      # Architecture, scénario de démo, écarts sprints, captures
├── jenkins/                   # Jenkins LTS en Docker (JCasC, Job DSL, Pipeline Graph View)
├── scripts/                   # Scripts portables (setup, demo, bootstrap, reset, smoke, perf)
├── tests/                     # Collection Postman/Newman et tests de charge JMeter 5.6.3
├── urbanflow_smart/           # Artefacts d'entraînement DL
└── Jenkinsfile                # Pipeline CI déclaratif complet
```

- [Architecture détaillée](docs/ARCHITECTURE.md)
- [Écarts par rapport aux Sprints 1 & 2](docs/ECARTS_SPRINTS.md)
- [Scénario de démonstration (8-10 min)](docs/DEMO.md)
- [CI Jenkins](jenkins/README.md)

---

## 9. Dépannage

- **Port `8080` occupé** : `setup_env.ps1` bascule automatiquement vers `8088` (ou le port libre suivant) dans `GATEWAY_HOST_PORT`.
- **PostgreSQL local sur `5432`** : en mode `dev`, ajuster `POSTGRES_HOST_PORT` dans `.env` (ex. `55432`).
- **Démarrage lent** : relancer `docker compose up -d --wait --wait-timeout 600` (échauffement TensorFlow ~35 s).
- **RAM Docker insuffisante (< 7 Go)** : allouer au moins 8 Go dans Docker Desktop.
- **Réinitialisation** : `powershell -File scripts/reset_demo.ps1 -Force` (conserve les 633 600 observations) ou `docker compose down -v`.

---

## 10. Auteurs & crédits

- **Binôme** : **Oussama Ech-Chourfi** et **Yasser Aboulkacem** — **EMSI Marrakech** (5e année), encadrant **M. LACHGAR**.
- **Jeu de données** : **PeMSD7** issu du dépôt public `STGCN_IJCAI-18` (VeritasYin).
