# UrbanFlow Smart — `road-network-service`

Microservice **Spring Boot 3.4 / Java 21** responsable du référentiel des **50 capteurs routiers PeMSD7**, des **arêtes pondérées** du graphe routier, de la consultation du voisinage et du calcul de la **matrice d'adjacence normalisée** alignée sur l'entraînement du modèle `GCN_LSTM`.

- **Port** : `8081`
- **Base PostgreSQL** : `urbanflow` — schéma privé `road_network` (rôle `road_network_user`, migrations Flyway, `ddl-auto=validate`)
- **Documentation OpenAPI / Swagger UI** : `/swagger-ui.html` et `/v3/api-docs`
- **Santé (Actuator)** : `/actuator/health` (sondes liveness / readiness uniquement)

---

## Convention exacte de construction du graphe et d'adjacence

Conformément au notebook d'entraînement (`UrbanFlow_Smart_Colab_GPU executer.ipynb`, cellules 4, 6 et 8) et aux matrices `adjacency_raw.npy` / `adjacency_normalized.npy` :

1. **Noyau gaussien et seuillage ($\sigma, \varepsilon$)** :
   - Sur les distances brutes $d_{ij}$ de `PeMSD7_W_228.csv` ($i \neq j$) :
     $$w_{ij} = \exp\!\left(-\frac{d_{ij}^2}{\sigma^2}\right)$$
   - Paramètres par défaut :
     - $\sigma = 1000\sqrt{10} \approx 3162{,}2776601683795$ (équivalent à $d_{\text{norm}} = d / 10\,000$ avec $\sigma_{\text{norm}}^2 = 0{,}1$)
     - $\varepsilon = 0{,}5$
   - Une arête orientée $i \to j$ ($i \neq j$) est créée si et seulement si $w_{ij} \ge \varepsilon$, avec `edge.distance` $= d_{ij}$ et `edge.weight` $= w_{ij} \in [\varepsilon, 1]$.
   - Chaque couple orienté $(i, j)$ est évalué tel quel (sans symétrisation forcée si la matrice fournie est asymétrique). Sur `PeMSD7_W_228.csv` (symétrique), les 50 capteurs produisent **456 arêtes orientées** (228 paires symétriques), avec un degré allant de **0 à 14 voisins** par capteur (le capteur `externalId = 167` est isolé au sein du sous-graphe des 50 capteurs ; 6 paires de capteurs distincts co-localisés ont $d_{ij} = 0$ et $w_{ij} = 1$).

2. **Matrice d'adjacence normalisée (`GET /api/graph/adjacency`, `normalization: "symmetric"`)** :
   - Adjacence binaire $A_{\text{raw}}$ : $A_{\text{raw}}[i, j] = 1{,}0$ si une arête $i \to j$ existe entre capteurs actifs ($i \neq j$), sinon $0{,}0$ (diagonale nulle).
   - Ajout des auto-connexions : $\hat{A} = A_{\text{raw}} + I$.
   - Normalisation spectrale symétrique de Kipf & Welling (GCN) :
     $$D_{ii} = \sum_{j} \hat{A}_{ij}, \qquad A_{\text{norm}} = D^{-1/2} \hat{A} D^{-1/2}$$
   - Les lignes et colonnes sont ordonnées par `externalId` croissant. Pour un capteur isolé, la diagonale vaut $1{,}0$.

---

## Endpoints REST

| Méthode | Chemin | Codes HTTP | Description |
|---|---|---|---|
| `POST` | `/api/sensors` | `201`, `400`, `409` | Création d'un capteur (`externalId` unique). |
| `GET` | `/api/sensors` | `200`, `400` | Liste paginée (`page=0`, `size=100`, max `500`, filtre `active`, tri `externalId` croissant). |
| `GET` | `/api/sensors/{id}` | `200`, `404` | Détail d'un capteur. |
| `PUT` | `/api/sensors/{id}` | `200`, `400`, `404`, `409` | Mise à jour d'un capteur. |
| `DELETE` | `/api/sensors/{id}` | `204`, `404` | Suppression logique (`active = false`). |
| `GET` | `/api/sensors/{id}/neighbors` | `200`, `404` | Arêtes sortantes vers les capteurs actifs, triées par distance croissante (`[]` si isolé). |
| `POST` | `/api/edges` | `201`, `400`, `404`, `409` | Création unitaire d'une arête avec calcul du poids $\exp(-d^2/\sigma^2)$. |
| `DELETE` | `/api/edges/{id}` | `204`, `404` | Suppression physique d'une arête. |
| `POST` | `/api/graph/import` | `201`, `400` | Import transactionnel des capteurs (créés par `externalId` croissant) et reconstruction des arêtes par seuil gaussien. |
| `GET` | `/api/graph` | `200` | Capteurs actifs et arêtes entre capteurs actifs. |
| `GET` | `/api/graph/adjacency` | `200`, `409` | Matrice $D^{-1/2}(A+I)D^{-1/2}$ (`409 GRAPH_EMPTY` si aucun capteur actif). |

Toutes les erreurs respectent le format `ErrorResponse` (`timestamp`, `status`, `code`, `message`, `path`, `traceId`) avec propagation de l'en-tête `X-Trace-Id`.

---

## Variables d'environnement

| Variable | Défaut | Description |
|---|---|---|
| `SERVER_PORT` | `8081` | Port HTTP d'écoute. |
| `DB_HOST` | `localhost` | Hôte PostgreSQL (`postgres` sous Docker Compose). |
| `DB_PORT` | `5432` | Port PostgreSQL. |
| `DB_NAME` | `urbanflow` | Nom de la base PostgreSQL. |
| `DB_USER` | `road_network_user` | Rôle PostgreSQL dédié au schéma `road_network`. |
| `DB_PASSWORD` | *(vide)* | Mot de passe du rôle `road_network_user` (fourni via `.env`). |
| `ROAD_NETWORK_GRAPH_SIGMA` | `3162.2776601683795` | Paramètre $\sigma$ du noyau gaussien (`urbanflow.graph.sigma`). |
| `ROAD_NETWORK_GRAPH_EPSILON` | `0.5` | Seuil $\varepsilon$ de création des arêtes (`urbanflow.graph.epsilon`). |
| `SPRING_PROFILES_ACTIVE` | *(défaut)* | `docker` en conteneur (journaux sobres). |

---

## Commandes de test et d'exécution (depuis la racine du monorepo)

```powershell
# 1. Tests unitaires et WebMvc via Maven dans Docker
docker run --rm -v "${PWD}/road-network-service:/app" -v m2cache:/root/.m2 -w /app maven:3.9-eclipse-temurin-21 mvn -B test

# 2. Démarrage avec Docker Compose
docker compose up -d --build road-network-service

# 3. Seed PeMSD7 (50 capteurs, 456 arêtes) et vérification vs adjacency_normalized.npy (<= 1e-4)
docker run --rm --network proj_jeedeeplearning_urbanflow-net -v "${PWD}:/work:ro" -w /work python:3.13-slim sh -c "pip install -q numpy && python scripts/seed_road_network.py --api http://road-network-service:8081"
```
