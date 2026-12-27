"""Contrôle de concurrence et configuration des threads TensorFlow pour ai-inference."""

from contextlib import contextmanager
import logging
import os
import threading
import time
from typing import Iterator

import tensorflow as tf

logger = logging.getLogger("ai_inference.concurrency")


def parse_max_concurrency(raw_value: str | None = None) -> int:
    raw = os.getenv("INFERENCE_MAX_CONCURRENCY", "2") if raw_value is None else raw_value
    raw = raw.strip()
    if not raw:
        return 2
    try:
        value = int(raw)
    except ValueError as exc:
        raise ValueError(f"INFERENCE_MAX_CONCURRENCY invalide ({raw!r}) : entier >= 1 attendu.") from exc
    if value < 1:
        raise ValueError(f"INFERENCE_MAX_CONCURRENCY doit être >= 1 (reçu : {value}).")
    return value


def parse_optional_positive_int(env_name: str) -> int | None:
    raw = os.getenv(env_name)
    if raw is None or not raw.strip():
        return None
    try:
        value = int(raw.strip())
    except ValueError as exc:
        raise ValueError(f"{env_name} invalide ({raw!r}) : entier > 0 attendu.") from exc
    if value <= 0:
        raise ValueError(f"{env_name} doit être > 0 (reçu : {value}).")
    return value


def configure_tf_threading() -> tuple[int, int]:
    """Configure les pools de threads TensorFlow avant la première opération TF."""
    intra = parse_optional_positive_int("TF_INTRA_OP_THREADS")
    inter = parse_optional_positive_int("TF_INTER_OP_THREADS")

    if intra is not None:
        tf.config.threading.set_intra_op_parallelism_threads(intra)
    if inter is not None:
        tf.config.threading.set_inter_op_parallelism_threads(inter)

    eff_intra = tf.config.threading.get_intra_op_parallelism_threads()
    eff_inter = tf.config.threading.get_inter_op_parallelism_threads()
    logger.info(
        "tf threading configured: intra_op=%s (requested=%s), inter_op=%s (requested=%s)",
        eff_intra,
        intra if intra is not None else "default",
        eff_inter,
        inter if inter is not None else "default",
    )
    return eff_intra, eff_inter


class InferenceConcurrencyLimiter:
    """Sémaphore borné protégeant l'accès concurrent à registry.predict."""

    def __init__(self, max_concurrency: int | None = None) -> None:
        self.max_concurrency = parse_max_concurrency() if max_concurrency is None else max_concurrency
        self._semaphore = threading.BoundedSemaphore(self.max_concurrency)
        logger.info("inference concurrency limiter initialized: max_concurrency=%d", self.max_concurrency)

    @contextmanager
    def acquire(self) -> Iterator[None]:
        t0 = time.perf_counter()
        self._semaphore.acquire()
        wait_ms = (time.perf_counter() - t0) * 1000.0
        logger.debug("inference semaphore acquired after %.2f ms", wait_ms)
        try:
            yield
        finally:
            self._semaphore.release()
