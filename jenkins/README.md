# CI / Jenkins (`jenkins/`)

Serveur **Jenkins LTS** (`2.580.3-lts-jdk21`) conteneurisé avec **JCasC** (Configuration as Code) et **Job DSL** pour exécuter le pipeline déclaratif [Jenkinsfile](../Jenkinsfile) du monorepo **UrbanFlow Smart**.

## Prérequis

1. **Arrêter la pile locale** avant de lancer un build CI afin d'éviter la contention CPU/RAM sur 4 CPU / ~7,7 Go :
   ```powershell
   docker compose down
   ```
2. Vérifier que `.env` à la racine contient `JENKINS_ADMIN_PASSWORD` (et optionnellement `GITHUB_TOKEN` si le dépôt est privé).

## Démarrage de Jenkins

```powershell
docker compose --env-file .env -f jenkins/docker-compose.yml -p urbanflow-jenkins up -d --build
```

- **URL locale** : `http://localhost:8090` (écoutant uniquement sur `127.0.0.1`).
- **Identifiant** : `admin` ; mot de passe lu depuis `JENKINS_ADMIN_PASSWORD` dans `.env`.
- Le job Pipeline **`urbanflow`** est créé automatiquement au démarrage par JCasC/Job DSL (checkout depuis GitHub branche `main`).

## Déclenchement et paramètres

- **Via l'interface Web** : ouvrir `http://localhost:8090/job/urbanflow/` et cliquer sur *Build with Parameters*.
- **Via le CLI Jenkins** :
  ```powershell
  curl.exe -s -o jenkins-cli.jar http://localhost:8090/jnlpJars/jenkins-cli.jar
  # Définir $env:JENKINS_AUTH = "admin:<JENKINS_ADMIN_PASSWORD>"
  java -jar jenkins-cli.jar -s http://localhost:8090 -auth $env:JENKINS_AUTH build urbanflow -s -v
  ```
- **Paramètres** :
  - `RUN_UNIT_TESTS` (`true`) : exécute `mvn test` sur les 4 services Spring Boot + `npm ci && npm run lint && vitest` sur le frontend.
  - `RUN_NEWMAN` (`true`) : exécute les 68 requêtes / 136 assertions Postman/Newman.
  - `RUN_JMETER` (`true`) : exécute le warmup (20 s) puis le profil `ci` (3 lecteurs / 2 prévisionnistes, 60 s) et vérifie `thresholds.json` (seuils `ci` : lectures `p95 <= 2000 ms`, comparaison `p95 <= 2500 ms`, prédictions `p95 <= 5000 ms`).
  - `KEEP_STACK` (`false`) : conserve la pile `urbanflow-ci` après le build pour débogage.
- **Durées mesurées** : **~15 à 23 minutes** selon les paramètres (`22m48s` pour un build complet avec tests unitaires et Newman sur le build n°5 ; `14m53s`–`15m42s` avec `RUN_UNIT_TESTS=false` et `RUN_NEWMAN=false`). La mise au point initiale a nécessité 4 builds d'ajustement (timeout pipeline porté à `90` min, `start_period: 180s` pour absorber la contention CPU Spring/TensorFlow).

## Rapports et statuts

- **JUnit** (`Test Result`) : résultats Surefire des 4 services Spring, Vitest (`frontend/reports/vitest-junit.xml`) et Newman (`tests/reports/newman-junit.xml`).
- **JMeter HTML (`JMeter ci`)** : rapport HTML interactif publié via `htmlpublisher` (CSP relâchée dans `JAVA_OPTS` uniquement pour l'affichage local) + archivage de `results.jtl` et `jmeter.log`.
- **Artefacts** : `reports/compose-logs.txt` et rapports JUnit/Newman archivés sur chaque build.
- **Statuts** :
  - **`SUCCESS`** : tous les tests, seuils de charge et scan de secrets sont verts.
  - **`UNSTABLE`** : tests fonctionnels verts, mais seuils JMeter `ci` dépassés (code retour `10` de `run_jmeter_ci.sh`).
  - **`FAILURE`** : échec de build, de test unitaire/intégration/Newman, ou fuite détectée par `scan_secrets.sh`.

## Limites et sécurité (laboratoire local uniquement)

- **Exécution en `root` + socket Docker** : le conteneur Jenkins tourne en `root` pour piloter `/var/run/docker.sock` ; cette configuration est réservée à un laboratoire local et ne doit pas être déployée en production telle quelle.
- **Épinglage des plugins** : `jenkins/plugins.txt` liste les plugins sans numéro de version ; un épinglage strict est recommandé en production.
- **Code évalué** : `Jenkinsfile` exécute le code poussé sur GitHub (`REPO_URL`, branche `main`), pas les modifications locales non poussées.
- **Machine partagée** : 4 CPU / ~7,7 Go partagés entre Jenkins, les 7 conteneurs `urbanflow-ci` et JMeter ; les métriques `ci` sont indicatives.
