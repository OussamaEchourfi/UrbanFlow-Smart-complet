-- Schéma road_network : capteurs et arêtes du graphe routier PeMSD7.
-- Note : PeMSD7_W_228.csv contient 6 paires de capteurs distincts co-localisés (distance = 0.0,
-- adjacency_raw = 1.0) parmi les 50 capteurs retenus ; CHECK (distance >= 0) avec source_id <> target_id
-- permet de stocker les distances brutes exactes sans les altérer.

CREATE TABLE sensor (
    id BIGSERIAL PRIMARY KEY,
    external_id INTEGER NOT NULL UNIQUE,
    name VARCHAR(100),
    display_x DOUBLE PRECISION NULL,
    display_y DOUBLE PRECISION NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE
);

CREATE TABLE edge (
    id BIGSERIAL PRIMARY KEY,
    source_id BIGINT NOT NULL REFERENCES sensor(id),
    target_id BIGINT NOT NULL REFERENCES sensor(id),
    distance DOUBLE PRECISION NOT NULL CHECK (distance >= 0),
    weight DOUBLE PRECISION NOT NULL CHECK (weight > 0 AND weight <= 1),
    CONSTRAINT uq_edge_source_target UNIQUE (source_id, target_id),
    CONSTRAINT chk_edge_no_self_loop CHECK (source_id <> target_id)
);

CREATE INDEX idx_edge_source_id ON edge(source_id);
