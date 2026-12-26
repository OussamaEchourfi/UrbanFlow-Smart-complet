# API Gateway (`api-gateway`)

Passerelle réactive **Spring Cloud Gateway** (`2024.0.3` / Spring Boot `3.4.5` / Java `21`) constituant le **seul point d'entrée publié** (`:8080`) de la plateforme **UrbanFlow Smart** en mode démonstration.

## Responsabilités

- **Authentification JWT HS256 sans état** (`POST /api/auth/login`, `GET /api/auth/me`) via Nimbus (`NimbusJwtEncoder` / `NimbusReactiveJwtDecoder`), avec hachage `BCrypt` au démarrage et vérification à temps constant.
- **Autorisation par rôle (RBAC)** : `ADMIN` et `ANALYSTE` (l'`ADMIN` hérite de tous les accès `ANALYSTE`).
- **Propagation d'identité sécurisée** : suppression systématique des en-têtes `Authorization`, `X-Auth-User` et `X-Auth-Role` entrants, puis injection de `X-Auth-User` et `X-Auth-Role` issus du jeton vérifié vers les services aval.
- **Traçabilité distribuée** : lecture ou génération UUID de `X-Trace-Id`, propagation vers les services aval et renvoi systématique dans la réponse HTTP et dans `ErrorResponse`.
- **CORS centralisé** (configuré uniquement dans la couche sécurité pour éviter les en-têtes en double) et **limitation de débit en mémoire** (avec purge automatique des clés expirées).
- **Normalisation des erreurs passerelle** au format commun `ErrorResponse` (`timestamp`, `status`, `code`, `message`, `path`, `traceId`) tout en transmettant **sans réécriture** les réponses métier des services aval (`400`, `404`, `409`, etc.).

## Routage vers les microservices aval

| Préfixes de chemin | Service cible | Timeout connexion / réponse |
|---|---|---|
| `/api/sensors/**`, `/api/edges/**`, `/api/graph/**` | `road-network-service` (`:8081`) | `2 s` / `30 s` |
| `/api/data/import` | `traffic-data-service` (`:8082`) | `2 s` / `300 s` *(streaming multipart sans mise en mémoire)* |
| `/api/data/**`, `/api/observations/**` | `traffic-data-service` (`:8082`) | `2 s` / `30 s` |
| `/api/predictions/**` | `traffic-forecast-service` (`:8083`) | `2 s` / `30 s` *(aucun retry automatique)* |

## Matrice des droits

| Endpoint / Méthode | Sans jeton | `ANALYSTE` | `ADMIN` |
|---|---|---|---|
| `POST /api/auth/login`, `OPTIONS /**`, `GET /actuator/health` | Autorisé | Autorisé | Autorisé |
| `GET /api/auth/me` | `401` | Autorisé | Autorisé |
| `GET /api/sensors/**`, `/api/edges/**`, `/api/graph/**` | `401` | Autorisé | Autorisé |
| `POST`, `PUT`, `DELETE` `/api/sensors/**`, `/api/edges/**` | `401` | `403` | Autorisé |
| `POST /api/graph/import` | `401` | `403` | Autorisé |
| `GET /api/observations/**` | `401` | Autorisé | Autorisé |
| Toutes méthodes `/api/data/**` | `401` | `403` | Autorisé |
| Toutes méthodes `/api/predictions/**` | `401` | Autorisé | Autorisé |
| Route inconnue (ex. `GET /api/inconnu`) | `401` | `404 ROUTE_NOT_FOUND` | `404 ROUTE_NOT_FOUND` |

## Comptes de démonstration (`.env.example`)

> Comptes destinés exclusivement à la démonstration locale, configurés par variables d'environnement (aucun secret codé en dur).

- **Administrateur** : `GATEWAY_ADMIN_USERNAME=admin` / `GATEWAY_ADMIN_PASSWORD=admin123` (`role = ADMIN`)
- **Analyste** : `GATEWAY_ANALYST_USERNAME=analyste` / `GATEWAY_ANALYST_PASSWORD=analyste123` (`role = ANALYSTE`)

## Variables d'environnement

| Variable | Défaut | Description |
|---|---|---|
| `GATEWAY_HOST_PORT` | `8080` | Port publié sur l'hôte Windows par Docker Compose (`8080` par défaut, surchargeable si `8080` est occupé) |
| `JWT_SECRET` | *(obligatoire, >= 32 octets)* | Clé secrète HMAC-SHA256 ; le service refuse de démarrer si absente ou trop courte |
| `JWT_EXPIRATION_MINUTES` | `60` | Durée de validité des jetons émis (en minutes) |
| `GATEWAY_ADMIN_USERNAME` / `GATEWAY_ADMIN_PASSWORD` | *(obligatoires)* | Identifiants du compte `ADMIN` |
| `GATEWAY_ANALYST_USERNAME` / `GATEWAY_ANALYST_PASSWORD` | *(obligatoires)* | Identifiants du compte `ANALYSTE` |
| `ROAD_NETWORK_URL` | `http://localhost:8081` | URL interne de `road-network-service` |
| `TRAFFIC_DATA_URL` | `http://localhost:8082` | URL interne de `traffic-data-service` |
| `TRAFFIC_FORECAST_URL` | `http://localhost:8083` | URL interne de `traffic-forecast-service` |
| `CORS_ALLOWED_ORIGINS` | `http://localhost:3000` | Origines CORS autorisées (liste séparée par virgules, `*` interdit) |
| `RATE_LIMIT_API_PER_MINUTE` | `600` | Quota par minute par utilisateur authentifié (ou IP) ; `<= 0` désactive |
| `RATE_LIMIT_LOGIN_PER_MINUTE` | `10` | Quota par minute par IP sur `POST /api/auth/login` ; `<= 0` désactive |

## Codes d'erreur produits par la Gateway

- `400 VALIDATION_ERROR` : corps JSON manquant ou invalide sur `/api/auth/login`
- `401 INVALID_CREDENTIALS` : identifiants incorrects (message identique pour utilisateur inconnu ou mauvais mot de passe)
- `401 UNAUTHORIZED` : jeton absent, expiré, falsifié, mauvais émetteur ou `alg=none`
- `403 FORBIDDEN` : rôle insuffisant pour la ressource demandée
- `404 ROUTE_NOT_FOUND` : route absente de la Gateway
- `429 RATE_LIMITED` : dépassement de quota (accompagné de l'en-tête `Retry-After`)
- `503 SERVICE_UNAVAILABLE` : microservice aval injoignable
- `504 GATEWAY_TIMEOUT` : délai de réponse du microservice aval dépassé

## Commandes de test

### Tests unitaires et d'intégration (MockWebServer)
```powershell
docker run --rm -v "${PWD}/api-gateway:/app" -v m2cache:/root/.m2 -w /app maven:3.9-eclipse-temurin-21 mvn -B test
```

### Smoke test complet sur le réseau Docker
```powershell
docker run --rm --network proj_jeedeeplearning_urbanflow-net --env-file .env -v "${PWD}:/work:ro" -w /work python:3.13-slim python scripts/smoke_gateway.py --api http://api-gateway:8080
```
