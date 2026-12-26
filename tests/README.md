# Suite de tests REST Postman / Newman (`tests/`)

Cette suite valide de bout en bout le contrat REST d'**UrbanFlow Smart** à travers l'API Gateway (`http://api-gateway:8080` sur le réseau Docker `urbanflow-net`), avec génération d'un rapport console et d'un rapport **JUnit XML** (`tests/reports/newman-junit.xml`, exploitable par Jenkins).

## Prérequis

1. La plateforme complète (7 conteneurs) est démarrée et à l'état `healthy` :
   ```powershell
   docker compose up -d
   docker compose ps
   ```
2. Les données PeMSD7 sont chargées en base (50 capteurs, 456 arêtes, 633 600 observations).
3. Le fichier `.env` à la racine définit `GATEWAY_ADMIN_USERNAME`, `GATEWAY_ADMIN_PASSWORD`, `GATEWAY_ANALYST_USERNAME` et `GATEWAY_ANALYST_PASSWORD`.

## Exécution

```powershell
powershell -ExecutionPolicy Bypass -File scripts/run_rest_tests.ps1
```

> **Attention (limitation de débit du login)** : ne pas enchaîner plus de 3 exécutions en moins d'une minute (la limite de login est de `10` requêtes/minute par IP ; chaque exécution de la collection effectue `3` logins).

## Couverture des 6 dossiers

- **00 - Santé et authentification** : `/actuator/health`, login `ADMIN` / `ANALYSTE`, `/api/auth/me`, rejet `401 INVALID_CREDENTIALS` et `400 VALIDATION_ERROR`.
- **01 - Sécurité (matrice des droits)** : accès sans jeton (`401`), jeton invalide (`401`), restrictions `ANALYSTE` (`403`) vs `ADMIN` (`200`), route inconnue (`404 ROUTE_NOT_FOUND`), anti-usurpation `X-Auth-User`.
- **02 - Réseau routier** : capteurs `1..50`, capteur isolé `#43` (`externalId=167`), graphe (`50` capteurs, `456` arêtes, poids `[0.5, 1]`), matrice d'adjacence symétrique `50x50` (`a[42][42] == 1.0`), contrôles `409`/`400`/`404`.
- **03 - Données de trafic** : résumé, séries temporelles, fenêtre `48x50`, validation `size=0` (`400`) et `WINDOW_INCOMPLETE` (`409`), import multipart CSV mixte (`6` rejets attendus, `0` insertion), fichier sans colonne `speed` (`400 MISSING_COLUMNS`), fichier `.txt` (`415 UNSUPPORTED_MEDIA_TYPE`).
- **04 - Prévision, comparaison, archivage** : prévisions `GCN_LSTM` et `LSTM` avec régression numérique sur `2012-06-07T13:30:00Z`, comparaison `MAE`/`RMSE` + idempotence de `computedAt`, filtrage paginé `/api/predictions`, cas d'erreur `404`/`400`/`409` et fin de série (`201` puis `409 OBSERVATIONS_MISSING`).
- **05 - Format d'erreur et traçabilité** : structure homogène `ErrorResponse`, propagation de `X-Trace-Id`, absence de stack trace dans les réponses d'erreur.
