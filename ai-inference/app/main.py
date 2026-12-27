from contextlib import asynccontextmanager
import os

os.environ.setdefault("TF_CPP_MIN_LOG_LEVEL", "2")

from fastapi import FastAPI, HTTPException
from fastapi.responses import JSONResponse

from .concurrency import InferenceConcurrencyLimiter, configure_tf_threading
from .model_loader import InputValidationError, ModelNotLoadedError, ModelRegistry
from .schemas import (
    HealthResponse,
    MetadataResponse,
    ModelInfoResponse,
    PredictRequest,
    PredictResponse,
    RuntimeEnvironment,
)

registry = ModelRegistry()
concurrency_limiter: InferenceConcurrencyLimiter | None = None


@asynccontextmanager
async def lifespan(_app: FastAPI):
    global concurrency_limiter
    configure_tf_threading()
    concurrency_limiter = InferenceConcurrencyLimiter()
    registry.load()
    yield


app = FastAPI(
    title="UrbanFlow Smart — ai-inference",
    description=(
        "Microservice d'inférence FastAPI pour la prévision à court terme (+5, +10, +15 min) "
        "de la vitesse du trafic sur PeMSD7 (50 capteurs) avec LSTM et GCN_LSTM."
    ),
    version="1.0.0",
    lifespan=lifespan,
)


@app.get(
    "/health",
    response_model=HealthResponse,
    response_model_by_alias=True,
    tags=["Système"],
)
def health():
    loaded = registry.loaded_model_names
    payload = HealthResponse(
        status="ok" if loaded else "unavailable",
        models_loaded=loaded,
        training_environment=registry.meta.get("environment", {}),
        runtime_environment=RuntimeEnvironment(**registry.get_runtime_environment()),
    )
    if not loaded:
        return JSONResponse(status_code=503, content=payload.model_dump(by_alias=True))
    return payload


@app.get(
    "/models",
    response_model=list[ModelInfoResponse],
    response_model_by_alias=True,
    tags=["Modèles"],
)
def list_models():
    return [ModelInfoResponse(**item) for item in registry.get_models_info()]


@app.get(
    "/metadata",
    response_model=MetadataResponse,
    response_model_by_alias=True,
    tags=["Modèles"],
)
def metadata():
    if not registry.meta:
        raise HTTPException(
            status_code=503,
            detail={
                "code": "MODEL_NOT_LOADED",
                "message": "Métadonnées d'inférence non chargées.",
            },
        )
    return MetadataResponse(
        available_models=registry.loaded_model_names,
        window_length=registry.get_window_lengths_by_public_name(),
        horizon_steps=registry.horizon_steps,
        step_minutes=registry.step_minutes,
        horizons_minutes=registry.horizons_minutes,
        n_sensors=registry.n_sensors,
        sensor_indices_pems228=[int(s) for s in registry.meta["sensor_indices_pems228"]],
        winner_validation=registry.meta.get("winner_validation", {}),
        training_environment=registry.meta.get("environment", {}),
        runtime_environment=RuntimeEnvironment(**registry.get_runtime_environment()),
        adjacency_note=(
            "gcn_lstm_L48.keras embarque la matrice d'adjacence normalisée fixe (50x50). "
            "Le champ 'adjacency' dans POST /predict est optionnel : s'il est fourni, sa "
            "conformité avec adjacency_normalized.npy ou adjacency_raw.npy (atol=1e-4) est vérifiée."
        ),
    )


@app.post(
    "/predict",
    response_model=PredictResponse,
    response_model_by_alias=True,
    tags=["Inférence"],
)
def predict(request: PredictRequest):
    if not registry.is_model_loaded(request.model):
        raise HTTPException(
            status_code=503,
            detail={
                "code": "MODEL_NOT_LOADED",
                "message": f"Le modèle '{request.model}' n'est pas chargé.",
            },
        )
    try:
        if concurrency_limiter is not None:
            with concurrency_limiter.acquire():
                result = registry.predict(
                    model_name=request.model,
                    window=request.window,
                    adjacency=request.adjacency,
                )
        else:
            result = registry.predict(
                model_name=request.model,
                window=request.window,
                adjacency=request.adjacency,
            )
    except ModelNotLoadedError as exc:
        raise HTTPException(
            status_code=503,
            detail={
                "code": "MODEL_NOT_LOADED",
                "message": str(exc),
            },
        ) from exc
    except InputValidationError as exc:
        raise HTTPException(status_code=422, detail=str(exc)) from exc
    return PredictResponse(**result)
