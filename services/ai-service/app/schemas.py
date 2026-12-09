from datetime import datetime
from typing import Literal
from uuid import UUID

from pydantic import BaseModel, Field


class HealthResponse(BaseModel):
    status: str


class InvestigateRequest(BaseModel):
    incidentId: UUID


class MetricEvidence(BaseModel):
    ref: str
    minuteTs: datetime
    total: int
    failed: int
    count4xx: int
    count5xx: int
    p50Ms: float | None = None
    p95Ms: float | None = None


class LogPatternEvidence(BaseModel):
    ref: str
    templateHash: str
    count: int
    level: str
    sampleMessages: list[str] = Field(default_factory=list)


class EvidencePacket(BaseModel):
    incidentId: UUID
    service: str
    kind: str
    status: str
    severity: str
    openedAt: datetime
    closedAt: datetime | None = None
    baselineMean: float
    baselineStd: float
    observedValue: float | None = None
    windowStart: datetime
    windowEnd: datetime
    metrics: list[MetricEvidence] = Field(default_factory=list)
    logPatterns: list[LogPatternEvidence] = Field(default_factory=list)


class EvidenceItem(BaseModel):
    type: Literal["log_pattern", "metric"]
    ref: str = Field(min_length=1, max_length=200)
    note: str = Field(min_length=1, max_length=500)


class LlmDiagnosis(BaseModel):
    cause: str = Field(min_length=1, max_length=400)
    explanation: str = Field(min_length=1, max_length=1500)
    evidence: list[EvidenceItem] = Field(default_factory=list, max_length=20)
    fix: str = Field(min_length=1, max_length=1000)
    confidence: Literal["LOW", "MEDIUM", "HIGH"]
    unsure: bool


class InvestigateResponse(BaseModel):
    incidentId: UUID
    cause: str
    explanation: str
    evidence: list[EvidenceItem]
    fix: str
    confidence: Literal["LOW", "MEDIUM", "HIGH"]
    unsure: bool
    model: str
