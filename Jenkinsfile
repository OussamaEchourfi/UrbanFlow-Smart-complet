pipeline {
    agent any

    options {
        timestamps()
        timeout(time: 90, unit: 'MINUTES')
        disableConcurrentBuilds()
        buildDiscarder(logRotator(numToKeepStr: '10'))
    }

    environment {
        COMPOSE_PROJECT_NAME = 'urbanflow-ci'
        COMPOSE_FILES = '-f docker-compose.yml -f docker-compose.ci.yml'
    }

    parameters {
        booleanParam(name: 'RUN_UNIT_TESTS', defaultValue: true, description: 'Exécuter les tests unitaires Maven et Vitest')
        booleanParam(name: 'RUN_NEWMAN', defaultValue: true, description: 'Exécuter la suite REST Postman/Newman')
        booleanParam(name: 'RUN_JMETER', defaultValue: true, description: 'Exécuter le test de charge JMeter profil ci')
        booleanParam(name: 'KEEP_STACK', defaultValue: false, description: 'Conserver la pile Docker urbanflow-ci après le build (débogage)')
    }

    stages {
        stage('Précondition') {
            steps {
                sh '''#!/usr/bin/env bash
set -euo pipefail

# Détecte toute pile locale UrbanFlow (projet Compose != urbanflow-ci ayant un service api-gateway)
LOCAL_CONTAINERS=$(docker ps --filter "label=com.docker.compose.service=api-gateway" --format '{{.ID}} {{.Label "com.docker.compose.project"}}' | awk '$2 != "urbanflow-ci" {print $1}' || true)
if [ -n "$LOCAL_CONTAINERS" ]; then
  echo "ERREUR : Des conteneurs d'une pile locale UrbanFlow sont en cours d'exécution." >&2
  echo "Arrêtez-les avant de lancer la CI (docker compose down) pour éviter toute contention CPU/RAM." >&2
  docker ps --filter "label=com.docker.compose.service=api-gateway" >&2
  exit 1
fi

echo "=== Versions des outils ==="
docker version --format 'Docker Client: {{.Client.Version}} | Server: {{.Server.Version}}'
docker compose version
mvn -v
node -v
newman -v
jmeter --version
python3 --version

CPUS=$(docker info --format '{{.NCPU}}')
MEM_BYTES=$(docker info --format '{{.MemTotal}}')
MEM_GIB=$(python3 -c "print(f'{${MEM_BYTES}/(1024**3):.2f}')")
echo "Ressources Docker : ${CPUS} CPU | ${MEM_GIB} GiB RAM"
if python3 -c "import sys; sys.exit(0 if ${MEM_BYTES} < 7 * (1024**3) else 1)"; then
  echo "AVERTISSEMENT : RAM Docker inférieure à 7 GiB (${MEM_GIB} GiB) ; risque de lenteur ou OOM."
fi
'''
            }
        }

        stage('Checkout') {
            steps {
                checkout scm
            }
        }

        stage('Configuration') {
            steps {
                sh '''#!/usr/bin/env bash
set -euo pipefail
set +x
chmod +x scripts/ci/*.sh
bash scripts/ci/make_env.sh
docker compose $COMPOSE_FILES config -q
'''
            }
        }

        stage('Tests unitaires') {
            when {
                expression { return params.RUN_UNIT_TESTS }
            }
            steps {
                sh '''#!/usr/bin/env bash
set -euo pipefail
export MAVEN_OPTS="-Xmx768m"

for svc in api-gateway road-network-service traffic-data-service traffic-forecast-service; do
  echo "=== mvn test : ${svc} ==="
  (cd "${svc}" && mvn -B test)
done

echo "=== frontend : npm ci, lint et Vitest ==="
(
  cd frontend
  mkdir -p reports
  npm ci
  npm run lint
  npx vitest run --reporter=junit --outputFile=reports/vitest-junit.xml
)
'''
                junit allowEmptyResults: false, testResults: '**/target/surefire-reports/*.xml,frontend/reports/vitest-junit.xml'
            }
        }

        stage('Construction des images') {
            steps {
                sh '''#!/usr/bin/env bash
set -euo pipefail
docker compose $COMPOSE_FILES build
'''
            }
        }

        stage('Démarrage de la pile') {
            steps {
                sh '''#!/usr/bin/env bash
set -euo pipefail
if ! docker compose $COMPOSE_FILES up -d --wait --wait-timeout 900; then
  echo "Première tentative up --wait échouée ; seconde tentative..."
  docker compose $COMPOSE_FILES up -d --wait --wait-timeout 900
fi
bash scripts/ci/wait_stack.sh

CI_NET=$(docker network ls --filter "label=com.docker.compose.project=${COMPOSE_PROJECT_NAME}" --format '{{.Name}}' | head -n1)
if [ -z "$CI_NET" ]; then
  echo "ERREUR : Réseau Docker introuvable pour ${COMPOSE_PROJECT_NAME}." >&2
  exit 1
fi
echo "Connexion de urbanflow-jenkins au réseau ${CI_NET}..."
docker network connect "$CI_NET" urbanflow-jenkins || true
'''
            }
        }

        stage('Données PeMSD7') {
            steps {
                sh '''#!/usr/bin/env bash
set -euo pipefail
mkdir -p data
TMP_DIR=$(mktemp -d /tmp/pemsd7-XXXXXX)
trap 'rm -rf "$TMP_DIR"' EXIT

echo "Téléchargement de PeMSD7_Full.zip..."
curl -fsSL "https://github.com/VeritasYin/STGCN_IJCAI-18/raw/master/dataset/PeMSD7_Full.zip" -o "${TMP_DIR}/PeMSD7_Full.zip"
unzip -q -o "${TMP_DIR}/PeMSD7_Full.zip" -d "${TMP_DIR}"

W_SRC=$(find "${TMP_DIR}" -name 'PeMSD7_W_228.csv' | head -n1)
V_SRC=$(find "${TMP_DIR}" -name 'PeMSD7_V_228.csv' | head -n1)
if [ -z "$W_SRC" ] || [ -z "$V_SRC" ]; then
  echo "ERREUR : PeMSD7_W_228.csv ou PeMSD7_V_228.csv absent de l'archive." >&2
  exit 1
fi
cp "$W_SRC" data/PeMSD7_W_228.csv
cp "$V_SRC" data/PeMSD7_V_228.csv

python3 - <<'PY'
import csv, pathlib
for name, exp_rows, exp_cols in [("PeMSD7_W_228.csv", 228, 228), ("PeMSD7_V_228.csv", 12672, 228)]:
    p = pathlib.Path("data") / name
    with p.open("r", encoding="utf-8") as f:
        rows = list(csv.reader(f))
    assert len(rows) == exp_rows, f"{name}: attendu {exp_rows} lignes, reçu {len(rows)}"
    assert len(rows[0]) == exp_cols, f"{name}: attendu {exp_cols} colonnes, reçu {len(rows[0])}"
    print(f"Vérifié {name} : {len(rows)}x{len(rows[0])}")
PY

python3 scripts/seed_road_network.py --api http://road-network-service:8081
python3 scripts/prepare_pemsd7_import.py --api http://road-network-service:8081

IMPORT_RESP=$(curl -fsS -m 900 -F "file=@data/pemsd7_v50_long.csv" -F "format=CSV" http://traffic-data-service:8082/api/data/import)
echo "Réponse import : ${IMPORT_RESP}"
IMP_STATUS=$(echo "$IMPORT_RESP" | jq -r '.status')
IMP_ROWS=$(echo "$IMPORT_RESP" | jq -r '.importedRows')
REJ_ROWS=$(echo "$IMPORT_RESP" | jq -r '.rejectedRows')
if [ "$IMP_STATUS" != "COMPLETED" ] || [ "$IMP_ROWS" != "633600" ] || [ "$REJ_ROWS" != "0" ]; then
  echo "ERREUR import PeMSD7 : status=${IMP_STATUS}, imported=${IMP_ROWS}, rejected=${REJ_ROWS}" >&2
  exit 1
fi

python3 scripts/verify_traffic_data.py --api http://traffic-data-service:8082
'''
            }
        }

        stage("Tests d'intégration") {
            steps {
                sh '''#!/usr/bin/env bash
set -euo pipefail
set +x

echo "=== smoke_ai_inference.py ==="
docker compose $COMPOSE_FILES exec -T ai-inference python - < scripts/smoke_ai_inference.py

echo "=== e2e_forecast.py ==="
python3 scripts/e2e_forecast.py --api http://traffic-forecast-service:8083 --ai http://ai-inference:8000

set -a
# shellcheck disable=SC1091
. ./.env
set +a

echo "=== smoke_gateway.py ==="
python3 scripts/smoke_gateway.py --api http://api-gateway:8080

echo "=== smoke_frontend.py ==="
python3 scripts/smoke_frontend.py --front http://frontend:3000
'''
            }
        }

        stage('Tests REST (Newman)') {
            when {
                expression { return params.RUN_NEWMAN }
            }
            steps {
                sh 'bash scripts/ci/run_newman_ci.sh'
                junit 'tests/reports/newman-junit.xml'
            }
        }

        stage('Tests de charge (JMeter)') {
            when {
                expression { return params.RUN_JMETER }
            }
            steps {
                script {
                    def rc = sh(script: 'bash scripts/ci/run_jmeter_ci.sh', returnStatus: true)
                    if (rc == 10) {
                        catchError(buildResult: 'UNSTABLE', stageResult: 'UNSTABLE') {
                            error('Seuils de charge JMeter (profil ci) dépassés.')
                        }
                    } else if (rc != 0) {
                        error("Échec technique de run_jmeter_ci.sh (code ${rc}).")
                    }
                }
                publishHTML(target: [
                    allowMissing: false,
                    alwaysLinkToLastBuild: true,
                    keepAll: true,
                    reportDir: 'tests/jmeter/reports/ci/html',
                    reportFiles: 'index.html',
                    reportName: 'JMeter ci'
                ])
                archiveArtifacts artifacts: 'tests/jmeter/reports/ci/results.jtl,tests/jmeter/reports/ci/html/**,tests/jmeter/reports/ci/jmeter.log', allowEmptyArchive: false
            }
        }
    }

    post {
        always {
            sh '''#!/usr/bin/env bash
set +e
set +x
mkdir -p reports
docker compose $COMPOSE_FILES logs --no-color > reports/compose-logs.txt 2>&1 || true
'''
            sh 'bash scripts/ci/scan_secrets.sh'
            archiveArtifacts artifacts: 'reports/**,tests/reports/**', allowEmptyArchive: true
            sh '''#!/usr/bin/env bash
set -euo pipefail
set +x
if [ "${KEEP_STACK:-false}" != "true" ]; then
  CI_NET=$(docker network ls --filter "label=com.docker.compose.project=${COMPOSE_PROJECT_NAME}" --format '{{.Name}}' | head -n1 || true)
  if [ -n "$CI_NET" ]; then
    docker network disconnect -f "$CI_NET" urbanflow-jenkins 2>/dev/null || true
  fi
  docker compose $COMPOSE_FILES down -v --remove-orphans || true
  rm -f .env data/*.csv
  echo "Conteneurs urbanflow-ci restants : $(docker ps -a --filter "label=com.docker.compose.project=${COMPOSE_PROJECT_NAME}" -q | wc -l)"
  echo "Volumes urbanflow-ci restants    : $(docker volume ls --filter "label=com.docker.compose.project=${COMPOSE_PROJECT_NAME}" -q | wc -l)"
fi
'''
        }
    }
}
