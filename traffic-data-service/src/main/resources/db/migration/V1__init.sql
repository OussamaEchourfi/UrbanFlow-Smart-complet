-- Schéma traffic_data : jobs d'import, observations de vitesse et rejets d'import.

CREATE TABLE import_job (
    id BIGSERIAL PRIMARY KEY,
    file_name VARCHAR(255) NOT NULL,
    format VARCHAR(10) NOT NULL CHECK (format IN ('CSV', 'JSON')),
    status VARCHAR(20) NOT NULL CHECK (status IN ('PENDING', 'RUNNING', 'COMPLETED', 'FAILED')),
    total_rows INTEGER NOT NULL DEFAULT 0,
    imported_rows INTEGER NOT NULL DEFAULT 0,
    rejected_rows INTEGER NOT NULL DEFAULT 0,
    started_at TIMESTAMPTZ NOT NULL,
    finished_at TIMESTAMPTZ NULL
);

CREATE TABLE observation (
    id BIGSERIAL PRIMARY KEY,
    import_job_id BIGINT NOT NULL REFERENCES import_job(id) ON DELETE RESTRICT,
    sensor_id BIGINT NOT NULL,
    timestamp TIMESTAMPTZ NOT NULL,
    speed DOUBLE PRECISION NOT NULL CHECK (speed >= 0),
    CONSTRAINT uq_observation_sensor_timestamp UNIQUE (sensor_id, timestamp)
);

CREATE INDEX idx_observation_sensor_timestamp_desc ON observation (sensor_id, timestamp DESC);
CREATE INDEX idx_observation_timestamp ON observation (timestamp);

CREATE TABLE import_rejection (
    id BIGSERIAL PRIMARY KEY,
    import_job_id BIGINT NOT NULL REFERENCES import_job(id) ON DELETE CASCADE,
    line_number INTEGER NOT NULL,
    reason VARCHAR(255) NOT NULL
);

CREATE INDEX idx_import_rejection_job_id ON import_rejection (import_job_id, id);
