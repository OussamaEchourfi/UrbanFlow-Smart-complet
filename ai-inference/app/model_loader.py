from dataclasses import dataclass
from datetime import datetime, timezone
import hashlib
import json
import logging
import os
from pathlib import Path
import platform
import sys
import time
from typing import Callable, Optional

import keras
from keras import layers
import numpy as np
import tensorflow as tf


def _build_logger() -> logging.Logger:
    log = logging.getLogger("urbanflow.ai_inference")
    log.setLevel(logging.INFO)
    if not log.handlers:
        handler = logging.StreamHandler(sys.stdout)
        handler.setLevel(logging.INFO)
        formatter = logging.Formatter("%(asctime)s %(levelname)s [%(name)s] %(message)s")
        handler.setFormatter(formatter)
        log.addHandler(handler)
    log.propagate = False
    return log


logger = _build_logger()

PUBLIC_TO_INTERNAL_MODEL: dict[str, str] = {
    "LSTM": "lstm",
    "GCN_LSTM": "gcn_lstm",
}
KNOWN_PUBLIC_MODELS: tuple[str, ...] = ("LSTM", "GCN_LSTM")


@keras.saving.register_keras_serializable(package="urbanflow")
class GraphConv(layers.Layer):
    """Convolution de graphe identique au notebook Colab (urbanflow>GraphConv)."""

    def __init__(self, units, adjacency, activation="relu", **kwargs):
        super().__init__(**kwargs)
        self.units = units
        self.adjacency_list = np.asarray(adjacency, dtype="float32").tolist()
        self.activation_name = activation
        self.activation = keras.activations.get(activation)

    def build(self, input_shape):
        self.adj = tf.constant(np.array(self.adjacency_list, dtype="float32"))
        self.w = self.add_weight(
            name="w",
            shape=(input_shape[-1], self.units),
            initializer="glorot_uniform",
        )
        self.b = self.add_weight(
            name="b",
            shape=(self.units,),
            initializer="zeros",
        )

    def call(self, x):  # x : (batch, L, N, F)
        agg = tf.einsum("nm,blmf->blnf", self.adj, x)
        return self.activation(tf.einsum("blnf,fu->blnu", agg, self.w) + self.b)

    def get_config(self):
        cfg = super().get_config()
        cfg.update(
            units=self.units,
            adjacency=self.adjacency_list,
            activation=self.activation_name,
        )
        return cfg


def _make_infer_fn(model: keras.Model, seq_len: int, n_sensors: int) -> Callable[[tf.Tensor], tf.Tensor]:
    """Compile une fonction d'inférence dédiée à une fenêtre unitaire (1, L, N)."""

    @tf.function(
        input_signature=[tf.TensorSpec(shape=(1, seq_len, n_sensors), dtype=tf.float32)],
        reduce_retracing=True,
    )
    def infer(x: tf.Tensor) -> tf.Tensor:
        return model(x, training=False)

    return infer


class InputValidationError(ValueError):
    """Erreur de validation des dimensions ou du contenu de la requête (HTTP 422)."""


class ModelNotLoadedError(RuntimeError):
    """Erreur levée lorsqu'un modèle connu n'est pas chargé dans le registre (HTTP 503)."""


@dataclass(frozen=True)
class LoadedModelMetadata:
    name: str
    internal_name: str
    filename: str
    version: str
    loaded_at: str
    window_length: int
    n_sensors: int


class ModelRegistry:
    """Charge une seule fois les modèles exportés, le scaler, l'adjacence et les métadonnées."""

    def __init__(self, models_dir: Optional[Path] = None) -> None:
        default_dir = Path(__file__).resolve().parent.parent / "models"
        self.models_dir = Path(os.getenv("MODELS_DIR", str(default_dir))).resolve()
        self.meta: dict = {}
        self.mean: np.ndarray = np.array([], dtype="float32")
        self.std: np.ndarray = np.array([], dtype="float32")
        self.adj_raw: np.ndarray = np.array([], dtype="float32")
        self.adj_norm: np.ndarray = np.array([], dtype="float32")
        self.models: dict[str, keras.Model] = {}
        self.infer_fns: dict[str, Callable[[tf.Tensor], tf.Tensor]] = {}
        self.model_info: dict[str, LoadedModelMetadata] = {}
        self.sensor_index_map: dict[int, int] = {}

    def _resolve_model_version(
        self,
        public_name: str,
        internal_name: str,
        seq_len: int,
        model_path: Path,
    ) -> str:
        for dict_key in ("model_versions", "versions", "modelVersions"):
            mapping = self.meta.get(dict_key)
            if isinstance(mapping, dict):
                val = mapping.get(public_name) or mapping.get(internal_name)
                if isinstance(val, str) and val.strip():
                    return val.strip()

        top_version = self.meta.get("model_version") or self.meta.get("version")
        if isinstance(top_version, str) and top_version.strip():
            return top_version.strip()

        digest8 = hashlib.sha256(model_path.read_bytes()).hexdigest()[:8]
        return f"L{seq_len}-{digest8}"

    def load(self) -> None:
        meta_path = self.models_dir / "meta.json"
        scaler_path = self.models_dir / "scaler.npz"
        adj_raw_path = self.models_dir / "adjacency_raw.npy"
        adj_norm_path = self.models_dir / "adjacency_normalized.npy"

        for required in (meta_path, scaler_path, adj_raw_path, adj_norm_path):
            if not required.is_file():
                raise FileNotFoundError(f"Artefact manquant : {required}")

        with meta_path.open("r", encoding="utf-8") as f:
            self.meta = json.load(f)

        sensor_ids = [int(s) for s in self.meta["sensor_indices_pems228"]]
        self.sensor_index_map = {sid: idx for idx, sid in enumerate(sensor_ids)}
        n_sensors = len(sensor_ids)

        scaler = np.load(scaler_path)
        mean = np.array(scaler["mean"], dtype="float32", copy=True)
        std = np.array(scaler["std"], dtype="float32", copy=True)

        if mean.shape != (n_sensors,) or std.shape != (n_sensors,):
            raise ValueError(
                f"Forme du scaler invalide : mean={mean.shape}, std={std.shape}, attendu=({n_sensors},)"
            )

        low_std_mask = std < 1e-8
        if np.any(low_std_mask):
            affected_indices = np.flatnonzero(low_std_mask).tolist()
            affected_sensors = [sensor_ids[idx] for idx in affected_indices]
            logger.warning(
                "scaler std < 1e-8 replaced by 1.0 in memory for sensor_indices=%s pems_sensor_ids=%s",
                affected_indices,
                affected_sensors,
            )
            std = np.where(low_std_mask, np.float32(1.0), std)

        self.mean = mean
        self.std = std
        self.adj_raw = np.asarray(np.load(adj_raw_path), dtype="float32")
        self.adj_norm = np.asarray(np.load(adj_norm_path), dtype="float32")

        if self.adj_raw.shape != (n_sensors, n_sensors) or self.adj_norm.shape != (n_sensors, n_sensors):
            raise ValueError(
                f"Forme d'adjacence invalide : raw={self.adj_raw.shape}, norm={self.adj_norm.shape}"
            )

        self.models.clear()
        self.infer_fns.clear()
        self.model_info.clear()

        models_cfg = self.meta.get("models", {})
        windows_cfg = self.meta.get("window_length", {})

        for public_name in KNOWN_PUBLIC_MODELS:
            internal_name = PUBLIC_TO_INTERNAL_MODEL[public_name]
            filename = models_cfg.get(internal_name)
            if not filename:
                logger.error("model configuration missing in meta.json: name=%s key=%s", public_name, internal_name)
                continue

            model_path = self.models_dir / filename
            try:
                if not model_path.is_file():
                    raise FileNotFoundError(f"Fichier introuvable : {model_path}")

                seq_len = int(windows_cfg[internal_name])
                version = self._resolve_model_version(public_name, internal_name, seq_len, model_path)
                model = keras.saving.load_model(model_path, compile=False)
                infer_fn = _make_infer_fn(model, seq_len, n_sensors)
                loaded_at = datetime.now(timezone.utc).isoformat().replace("+00:00", "Z")

                self.models[public_name] = model
                self.infer_fns[public_name] = infer_fn
                self.model_info[public_name] = LoadedModelMetadata(
                    name=public_name,
                    internal_name=internal_name,
                    filename=filename,
                    version=version,
                    loaded_at=loaded_at,
                    window_length=seq_len,
                    n_sensors=n_sensors,
                )
                logger.info(
                    "model loaded: name=%s version=%s file=%s window=%d sensors=%d",
                    public_name,
                    version,
                    filename,
                    seq_len,
                    n_sensors,
                )
            except Exception as exc:  # noqa: BLE001
                logger.error(
                    "failed to load model: name=%s file=%s error=%s",
                    public_name,
                    filename,
                    exc,
                )

        # Échauffement après chargement avec une fenêtre constante égale à mean
        total_warmup_t0 = time.perf_counter()
        for public_name in self.loaded_model_names:
            seq_len = self.model_info[public_name].window_length
            warmup_window = np.tile(self.mean, (seq_len, 1)).tolist()
            t0 = time.perf_counter()
            _ = self.predict(model_name=public_name, window=warmup_window)
            warmup_ms = (time.perf_counter() - t0) * 1000.0
            logger.info("model warmup completed: name=%s duration_ms=%.2f", public_name, warmup_ms)

        total_warmup_ms = (time.perf_counter() - total_warmup_t0) * 1000.0
        logger.info("warmup total duration_ms=%.2f", total_warmup_ms)
        logger.info("ai-inference ready: models=%s", self.loaded_model_names)

    @property
    def loaded_model_names(self) -> list[str]:
        return [name for name in KNOWN_PUBLIC_MODELS if name in self.infer_fns]

    def is_model_loaded(self, public_name: str) -> bool:
        return public_name in self.infer_fns

    def get_models_info(self) -> list[dict]:
        return [
            {
                "name": self.model_info[name].name,
                "version": self.model_info[name].version,
                "loadedAt": self.model_info[name].loaded_at,
                "windowLength": self.model_info[name].window_length,
                "nSensors": self.model_info[name].n_sensors,
            }
            for name in self.loaded_model_names
        ]

    def get_window_lengths_by_public_name(self) -> dict[str, int]:
        windows_cfg = self.meta.get("window_length", {})
        result: dict[str, int] = {}
        for public_name in KNOWN_PUBLIC_MODELS:
            internal_name = PUBLIC_TO_INTERNAL_MODEL[public_name]
            if internal_name in windows_cfg:
                result[public_name] = int(windows_cfg[internal_name])
        return result

    @staticmethod
    def get_runtime_environment() -> dict:
        return {
            "tensorflow": tf.__version__,
            "keras": keras.__version__,
            "python": platform.python_version(),
            "gpuVisible": len(tf.config.list_physical_devices("GPU")) > 0,
        }

    @property
    def n_sensors(self) -> int:
        return len(self.meta["sensor_indices_pems228"])

    @property
    def horizon_steps(self) -> int:
        return int(self.meta["horizon_steps"])

    @property
    def step_minutes(self) -> int:
        return int(self.meta["step_minutes"])

    @property
    def horizons_minutes(self) -> list[int]:
        return [i * self.step_minutes for i in range(1, self.horizon_steps + 1)]

    def _validate_matrix(self, data: list[list[float]], expected_shape: tuple[int, int], field_name: str) -> np.ndarray:
        try:
            arr = np.asarray(data, dtype="float32")
        except (TypeError, ValueError) as exc:
            raise InputValidationError(
                f"Champ '{field_name}' invalide : matrice 2D de nombres attendue."
            ) from exc

        if arr.ndim != 2 or arr.shape != expected_shape:
            raise InputValidationError(
                f"Forme de '{field_name}' invalide : reçu {tuple(arr.shape)}, attendu {expected_shape}."
            )
        if not np.isfinite(arr).all():
            raise InputValidationError(f"Champ '{field_name}' contient des valeurs NaN ou infinies.")
        return arr

    def _check_adjacency(self, adjacency: Optional[list[list[float]]]) -> None:
        if adjacency is not None:
            self._match_adjacency_label(adjacency)

    def _match_adjacency_label(self, adjacency: list[list[float]]) -> str:
        adj = self._validate_matrix(adjacency, (self.n_sensors, self.n_sensors), "adjacency")
        if np.allclose(adj, self.adj_norm, atol=1e-4):
            return "matched_normalized"
        if np.allclose(adj, self.adj_raw, atol=1e-4):
            return "matched_raw"
        raise InputValidationError(
            "La matrice d'adjacence fournie ne correspond pas au graphe fixe utilisé lors de "
            "l'entraînement (ni adjacency_normalized.npy, ni adjacency_raw.npy). "
            "Omettez 'adjacency' ou envoyez le graphe exporté par road-network-service."
        )

    def predict(
        self,
        model_name: str,
        window: list[list[float]],
        adjacency: Optional[list[list[float]]] = None,
    ) -> dict:
        if model_name not in KNOWN_PUBLIC_MODELS:
            raise InputValidationError(
                f"Modèle inconnu '{model_name}'. Disponibles : {list(KNOWN_PUBLIC_MODELS)}."
            )
        if model_name not in self.infer_fns:
            raise ModelNotLoadedError(
                f"Le modèle '{model_name}' n'est pas chargé dans le service ai-inference."
            )

        info = self.model_info[model_name]
        seq_len = info.window_length
        win = self._validate_matrix(window, (seq_len, self.n_sensors), "window")
        self._check_adjacency(adjacency)

        t0 = time.perf_counter()
        x_norm = ((win - self.mean) / self.std).astype("float32")[np.newaxis, :, :]
        y_norm = self.infer_fns[model_name](tf.constant(x_norm)).numpy()[0]  # (H, N)
        y_pred = y_norm * self.std + self.mean
        latency_ms = (time.perf_counter() - t0) * 1000.0

        return {
            "model": model_name,
            "modelVersion": info.version,
            "horizonMinutes": self.horizons_minutes,
            "predictions": [[round(float(v), 4) for v in row] for row in y_pred],
            "latencyMs": round(latency_ms, 3),
        }
