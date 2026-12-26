-- Schéma forecast : archivage des prévisions, valeurs prédites (+5, +10, +15 min) et comparaisons observé/prédit.

CREATE TABLE prediction (
    id BIGSERIAL PRIMARY KEY,
    sensor_id BIGINT NOT NULL,
    model_type VARCHAR(20) NOT NULL CHECK (model_type IN ('LSTM', 'GCN_LSTM')),
    model_version VARCHAR(50) NULL,
    horizon_minutes INTEGER NOT NULL,
    reference_time TIMESTAMPTZ NOT NULL,
    requested_at TIMESTAMPTZ NOT NULL,
    latency_ms DOUBLE PRECISION NULL,
    total_latency_ms DOUBLE PRECISION NULL,
    status VARCHAR(10) NOT NULL CHECK (status IN ('SUCCESS', 'FAILED')),
    error_code VARCHAR(50) NULL,
    requested_by VARCHAR(100) NOT NULL,
    CONSTRAINT chk_prediction_success_fields CHECK (
        status <> 'SUCCESS' OR (model_version IS NOT NULL AND latency_ms IS NOT NULL)
    )
);

CREATE INDEX idx_prediction_sensor_requested_at_desc ON prediction (sensor_id, requested_at DESC);
CREATE INDEX idx_prediction_requested_at_desc ON prediction (requested_at DESC);

CREATE TABLE predicted_value (
    id BIGSERIAL PRIMARY KEY,
    prediction_id BIGINT NOT NULL REFERENCES prediction(id) ON DELETE CASCADE,
    step_index INTEGER NOT NULL,
    target_time TIMESTAMPTZ NOT NULL,
    speed DOUBLE PRECISION NOT NULL,
    CONSTRAINT uq_predicted_value_step UNIQUE (prediction_id, step_index)
);

CREATE TABLE comparison (
    id BIGSERIAL PRIMARY KEY,
    prediction_id BIGINT NOT NULL UNIQUE REFERENCES prediction(id) ON DELETE CASCADE,
    mae DOUBLE PRECISION NOT NULL,
    rmse DOUBLE PRECISION NOT NULL,
    nb_points INTEGER NOT NULL,
    computed_at TIMESTAMPTZ NOT NULL
);
