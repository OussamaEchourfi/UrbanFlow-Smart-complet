# UrbanFlow Smart — `ai-inference` (FastAPI)

Microservice interne d'inférence IA (appelé par `traffic-forecast-service`) servant les modèles **LSTM** (`lstm_L48.keras`) et **GCN_LSTM** (`gcn_lstm_L48.keras`) pour prédire les vitesses de trafic à **+5, +10 et +15 minutes** sur les **50 capteurs PeMSD7**.

## Structure

```text
ai-inference/
├── app/
│   ├── __init__.py
│   ├── main.py           # Endpoints REST (/health, /models, /metadata, /predict)
│   ├── model_loader.py   # Couche GraphConv, registre, normalisation, warm-up, latence
│   └── schemas.py        # Schémas Pydantic v2 (camelCase, contrat Sprint 2)
├── models/               # Volume monté en lecture seule (/app/models)
│   ├── gcn_lstm_L48.keras
│   ├── lstm_L48.keras
│   ├── scaler.npz
│   ├── adjacency_raw.npy
│   ├── adjacency_normalized.npy
│   └── meta.json
├── requirements.txt      # tensorflow==2.21.0, keras==3.15.1
├── Dockerfile            # Exécution non-root (appuser) + HEALTHCHECK sur /health
└── .dockerignore
```

## Démarrage avec Docker Compose

```powershell
# Depuis la racine du monorepo
docker compose up -d --build ai-inference
```

Variable d'environnement : `MODELS_DIR` (défaut : `/app/models` en conteneur, `./models` en local).

## Concurrence et calibration CPU (`scripts/bench_ai_inference.py`)

La couche REST protège `registry.predict` par un sémaphore borné (`INFERENCE_MAX_CONCURRENCY`, défaut Docker `4`) et permet de régler les pools de threads TensorFlow avant toute opération TF (`TF_INTRA_OP_THREADS`, défaut Docker `1` ; `TF_INTER_OP_THREADS`, vide = défaut TF). `latencyMs` conserve exactement son périmètre (sans le temps d'attente du sémaphore).

### Calibration (machine Docker 4 CPU / 7,69 GiB RAM, 30 s par point)

**Grille 1 — `INFERENCE_MAX_CONCURRENCY` × clients (threads TF par défaut)** :

| `INFERENCE_MAX_CONCURRENCY` | `clients=1` (`pred/s`, p95) | `clients=4` (`pred/s`, p95) | `clients=8` (`pred/s`, p95) | Erreurs |
|---:|---:|---:|---:|---:|
| `1` | `5.23` (`367.7 ms`) | `4.89` (`1405.2 ms`) | `5.00` (`2520.5 ms`) | `0` |
| `2` | `4.38` (`443.2 ms`) | `5.83` (`1341.5 ms`) | `6.09` (`2342.8 ms`) | `0` |
| `4` | `4.77` (`394.7 ms`) | `6.13` (`1492.7 ms`) | **`6.13`** (`2455.4 ms`) | `0` |

**Grille 2 — `TF_INTRA_OP_THREADS` à `clients=8` (`INFERENCE_MAX_CONCURRENCY=4`)** :

| `TF_INTRA_OP_THREADS` | `pred/s` | `p50` (ms) | `p95` (ms) | Erreurs |
|---:|---:|---:|---:|---:|
| **`1`** | **`9.93`** | **`706.0`** | **`1457.3`** | **`0`** |
| `2` | `7.43` | `939.8` | `2193.4` | `0` |
| `4` | `6.09` | `1187.7` | `2353.7` | `0` |

**Choix retenu** : `INFERENCE_MAX_CONCURRENCY=4` et `TF_INTRA_OP_THREADS=1` (maximise le débit à 8 clients à `9.93 pred/s`, +62 % vs défaut TF, avec `p95 = 1457.3 ms < 5 s` et `0` erreur). Sur de petits tenseurs `(1, 48, 50)`, limiter `intra_op` à `1` supprime la contention inter-threads tout en permettant à 4 inférences parallèles de saturer proprement les 4 cœurs.

## Contrat REST (Sprint 2)

| Méthode | Chemin | Codes HTTP | Description |
|---|---|---|---|
| `GET` | `/health` | `200` / `503` | État du service (`ok` ou `unavailable`), `modelsLoaded`, `trainingEnvironment`, `runtimeEnvironment`. |
| `GET` | `/models` | `200` | Liste des modèles réellement chargés (`name`, `version`, `loadedAt`, `windowLength`, `nSensors`). |
| `GET` | `/metadata` | `200` / `503` | Métadonnées complètes (`sensor_indices_pems228`, horizons, `trainingEnvironment`, `runtimeEnvironment`). |
| `POST` | `/predict` | `200` / `422` / `503` | Prévision `(3, 50)` en vitesses brutes à `+5, +10, +15 min` et mesure `latencyMs`. |

### `GET /models`

```json
[
  {
    "name": "LSTM",
    "version": "L48-3b9f1c2a",
    "loadedAt": "2026-12-25T20:10:00.123456Z",
    "windowLength": 48,
    "nSensors": 50
  },
  {
    "name": "GCN_LSTM",
    "version": "L48-8a4d7e10",
    "loadedAt": "2026-12-25T20:10:01.456789Z",
    "windowLength": 48,
    "nSensors": 50
  }
]
```

`version` est lue depuis `meta.json` si une clé de version est présente, sinon construite une seule fois au chargement sous la forme `L48-<8 premiers caractères du sha256 du fichier .keras>`.

### `GET /health`

```json
{
  "status": "ok",
  "modelsLoaded": ["LSTM", "GCN_LSTM"],
  "trainingEnvironment": {
    "gpu": "NVIDIA L4, 23034 MiB",
    "tensorflow": "2.21.0",
    "keras": "3.15.1",
    "python": "3.13.18",
    "gpu_visible_to_tf": true
  },
  "runtimeEnvironment": {
    "tensorflow": "2.21.0",
    "keras": "3.15.1",
    "python": "3.13.13",
    "gpuVisible": false
  }
}
```

### `POST /predict`

**Requête JSON :**
```json
{
  "model": "GCN_LSTM",
  "window": [[52.18, 61.0, "... (50 capteurs)"], "... (48 pas de temps)"],
  "adjacency": null
}
```

- `model` : `"LSTM"` ou `"GCN_LSTM"`.
- `window` : matrice `(48, 50)` de vitesses **brutes** (non normalisées), dans l'ordre exact de `sensor_indices_pems228` exposé par `GET /metadata`.
- `adjacency` *(optionnel)* : matrice `(50, 50)`. Si fournie, elle est comparée à `adjacency_normalized.npy` puis `adjacency_raw.npy` (`atol=1e-4`, sinon `422`). Elle n'est jamais injectée dans le modèle (`gcn_lstm_L48.keras` embarque l'adjacence fixe normalisée dans sa couche `GraphConv`).

**Réponse `200 OK` :**
```json
{
  "model": "GCN_LSTM",
  "modelVersion": "L48-8a4d7e10",
  "horizonMinutes": [5, 10, 15],
  "predictions": [
    ["... (50 vitesses brutes à +5 min)"],
    ["... (50 vitesses brutes à +10 min)"],
    ["... (50 vitesses brutes à +15 min)"]
  ],
  "latencyMs": 3.412
}
```

**Périmètre de `latencyMs` :** chronomètre la normalisation NumPy `((window - mean) / std)`, l'inférence TensorFlow/Keras (`@tf.function` pré-échauffée au démarrage + conversion `.numpy()`) et la dé-normalisation NumPy `(y_norm * std + mean)`. La désérialisation/validation Pydantic, la vérification des dimensions/adjacence et la sérialisation JSON ne sont pas incluses.

**Codes d'erreur :**
- `422 Unprocessable Entity` : dimensions différentes de `(48, 50)`, nom de modèle invalide, valeurs non numériques / `NaN` / infinies, ou `adjacency` incohérente avec le graphe d'entraînement.
- `503 Service Unavailable` : modèle connu (`LSTM` ou `GCN_LSTM`) mais non chargé dans le registre (`{"detail": {"code": "MODEL_NOT_LOADED", "message": "..."}}`).
