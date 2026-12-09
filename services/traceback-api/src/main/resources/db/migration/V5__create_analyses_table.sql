CREATE TABLE analyses (
    id UUID PRIMARY KEY,
    incident_id UUID NOT NULL UNIQUE REFERENCES incidents (id) ON DELETE CASCADE,
    created_at TIMESTAMPTZ NOT NULL,
    cause VARCHAR(400) NOT NULL,
    explanation TEXT NOT NULL,
    evidence_json TEXT NOT NULL,
    fix TEXT NOT NULL,
    confidence VARCHAR(16) NOT NULL,
    unsure BOOLEAN NOT NULL,
    model VARCHAR(100) NOT NULL,
    CONSTRAINT chk_analyses_confidence CHECK (confidence IN ('LOW', 'MEDIUM', 'HIGH'))
);
