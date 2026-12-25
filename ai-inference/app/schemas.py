from typing import Literal, Optional

from pydantic import BaseModel, ConfigDict, Field


ModelName = Literal["LSTM", "GCN_LSTM"]


class PredictRequest(BaseModel):
    model: ModelName = Field(
        ...,
        description="Modèle à utiliser pour la prévision : 'LSTM' ou 'GCN_LSTM'.",
    )
    window: list[list[float]] = Field(
        ...,
        description=(
            "Fenêtre temporelle des vitesses brutes de forme (L, N) = (48, 50), "
            "avec les capteurs dans l'ordre exact de meta.json['sensor_indices_pems228']."
        ),
    )
    adjacency: Optional[list[list[float]]] = Field(
        default=None,
        description=(
            "Matrice d'adjacence optionnelle (50, 50), brute ou normalisée. "
            "Si fournie, sa conformité avec adjacency_normalized.npy ou adjacency_raw.npy "
            "(atol=1e-4) est vérifiée ; elle n'est jamais injectée dans le modèle."
        ),
    )


class PredictResponse(BaseModel):
    """Réponse REST de POST /predict (contrat Sprint 2, camelCase)."""

    model_config = ConfigDict(populate_by_name=True)

    model: ModelName
    model_version: str = Field(..., alias="modelVersion")
    horizon_minutes: list[int] = Field(..., alias="horizonMinutes")
    predictions: list[list[float]]
    # Périmètre chronométré de latencyMs :
    # inclut la normalisation NumPy ((window - mean) / std), l'inférence TensorFlow/Keras
    # (@tf.function + transfert .numpy()) et la dé-normalisation NumPy (y_norm * std + mean).
    # Exclut le parsing/validation Pydantic, la validation des matrices et l'arrondi JSON.
    latency_ms: float = Field(..., alias="latencyMs")


class ModelInfoResponse(BaseModel):
    model_config = ConfigDict(populate_by_name=True)

    name: ModelName
    version: str
    loaded_at: str = Field(..., alias="loadedAt")
    window_length: int = Field(..., alias="windowLength")
    n_sensors: int = Field(..., alias="nSensors")


class RuntimeEnvironment(BaseModel):
    model_config = ConfigDict(populate_by_name=True)

    tensorflow: str
    keras: str
    python: str
    gpu_visible: bool = Field(..., alias="gpuVisible")


class HealthResponse(BaseModel):
    model_config = ConfigDict(populate_by_name=True)

    status: Literal["ok", "unavailable"]
    models_loaded: list[ModelName] = Field(..., alias="modelsLoaded")
    training_environment: dict = Field(..., alias="trainingEnvironment")
    runtime_environment: RuntimeEnvironment = Field(..., alias="runtimeEnvironment")


class MetadataResponse(BaseModel):
    model_config = ConfigDict(populate_by_name=True)

    available_models: list[ModelName]
    window_length: dict[str, int]
    horizon_steps: int
    step_minutes: int
    horizons_minutes: list[int]
    n_sensors: int
    sensor_indices_pems228: list[int]
    winner_validation: dict
    training_environment: dict = Field(..., alias="trainingEnvironment")
    runtime_environment: RuntimeEnvironment = Field(..., alias="runtimeEnvironment")
    adjacency_note: str
