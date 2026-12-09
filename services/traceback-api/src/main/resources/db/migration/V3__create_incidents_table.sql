CREATE TABLE incidents (
    id UUID PRIMARY KEY,
    service VARCHAR(100) NOT NULL,
    kind VARCHAR(32) NOT NULL,
    status VARCHAR(16) NOT NULL,
    severity VARCHAR(16) NOT NULL,
    opened_at TIMESTAMPTZ NOT NULL,
    closed_at TIMESTAMPTZ,
    baseline_mean DOUBLE PRECISION NOT NULL,
    baseline_std DOUBLE PRECISION NOT NULL,
    CONSTRAINT chk_incidents_kind CHECK (kind IN ('ERROR_RATE', 'LATENCY_P95')),
    CONSTRAINT chk_incidents_status CHECK (status IN ('OPEN', 'CLOSED')),
    CONSTRAINT chk_incidents_severity CHECK (severity IN ('WARNING', 'CRITICAL')),
    CONSTRAINT chk_incidents_baseline_std CHECK (baseline_std >= 0),
    CONSTRAINT chk_incidents_closed_at CHECK (
        (status = 'OPEN' AND closed_at IS NULL)
        OR (status = 'CLOSED' AND closed_at IS NOT NULL)
    )
);

CREATE UNIQUE INDEX uq_incidents_open_service_kind
    ON incidents (service, kind)
    WHERE status = 'OPEN';
