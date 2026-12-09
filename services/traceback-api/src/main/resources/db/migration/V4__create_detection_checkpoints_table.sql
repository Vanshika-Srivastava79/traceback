CREATE TABLE detection_checkpoints (
    service VARCHAR(100) PRIMARY KEY,
    last_processed_minute TIMESTAMPTZ NOT NULL
);
