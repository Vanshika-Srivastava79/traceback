CREATE TABLE api_keys (
    id UUID PRIMARY KEY,
    name VARCHAR(100) NOT NULL,
    key_hash VARCHAR(64) NOT NULL UNIQUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    revoked BOOLEAN NOT NULL DEFAULT FALSE
);

CREATE TABLE log_events (
    id UUID PRIMARY KEY,
    received_at TIMESTAMPTZ NOT NULL,
    ts TIMESTAMPTZ NOT NULL,
    service VARCHAR(100) NOT NULL,
    level VARCHAR(16) NOT NULL,
    message VARCHAR(8192) NOT NULL,
    template_hash VARCHAR(64),
    http_status INTEGER,
    duration_ms BIGINT,
    trace_id VARCHAR(128),
    version VARCHAR(64)
);

CREATE INDEX idx_log_events_service_ts ON log_events (service, ts);
CREATE INDEX idx_log_events_template_hash ON log_events (template_hash);
