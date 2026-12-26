# Tests de charge JMeter (`tests/jmeter/`)

Suite de tests de charge et de stress rejouable exécutée dans Docker (**Apache JMeter 5.6.3**) contre l'API Gateway (`http://api-gateway:8080` sur `urbanflow-net`).

## Prérequis

1. Les 7 conteneurs de la plateforme sont démarrés et `healthy` (`docker compose up -d`).
2. Les données PeMSD7 sont chargées en base (`633 600` observations).
3. Le fichier `.env` définit `GATEWAY_ANALYST_USERNAME` et `GATEWAY_ANALYST_PASSWORD`.

## Exécution

```powershell
powershell -ExecutionPolicy Bypass -File scripts/run_jmeter.ps1
```

> **Limitation de débit** : pendant l'exécution, [docker-compose.perf.yml](../../docker-compose.perf.yml) désactive temporairement le limiteur de la Gateway (`RATE_LIMIT_API_PER_MINUTE=0`, `RATE_LIMIT_LOGIN_PER_MINUTE=0`). À la fin du script (bloc `finally`), la Gateway est **automatiquement rétablie** dans sa configuration normale et les prévisions créées pendant le test sont supprimées.

## Profils exécutés

| Profil | Lecteurs / Prévisionnistes | Ramp-up | Durée | Rôle |
|---|---|---|---|---|
| `warmup` | `1` / `1` | `5 s` | `20 s` | Échauffement JIT/caches (rapport écarté) |
| `baseline` | `1` / `1` | `5 s` | `60 s` | Référence nominale sans contention |
| `load` | `6` / `4` | `20 s` | `120 s` | Charge soutenue (évaluée par `thresholds.json`) |
| `stress25` | `15` / `10` | `30 s` | `120 s` | Montée en charge informative (25 utilisateurs) |
| `stress50` | `30` / `20` | `30 s` | `120 s` | Stress fort informatif (50 utilisateurs) |

## Interprétation & limites

- JMeter, les 4 microservices Spring Boot, PostgreSQL et TensorFlow/Keras (en mode **CPU**) s'exécutent sur la même machine hôte : les latences et débits mesurés sont donc indicatifs d'un environnement mono-machine et non représentatifs d'un cluster de production.
- Sous forte charge (`stress25` / `stress50`), des erreurs `503` (`AI_TIMEOUT`, `CIRCUIT_OPEN`) peuvent apparaître et sont comptabilisées telles quelles dans `RESULTS.md` et les rapports HTML.
