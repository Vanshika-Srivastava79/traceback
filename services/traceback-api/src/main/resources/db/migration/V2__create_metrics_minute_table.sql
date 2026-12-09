CREATE TABLE metrics_minute (
    service VARCHAR(100) NOT NULL,
    minute_ts TIMESTAMPTZ NOT NULL,
    total BIGINT NOT NULL,
    failed BIGINT NOT NULL,
    count_4xx BIGINT NOT NULL,
    count_5xx BIGINT NOT NULL,
    p50_ms DOUBLE PRECISION,
    p95_ms DOUBLE PRECISION,
    PRIMARY KEY (service, minute_ts)
);
