package com.traceback.tracebackapi.evidence;

import com.traceback.tracebackapi.incident.Incident.AnomalyKind;
import com.traceback.tracebackapi.incident.Incident.IncidentSeverity;
import com.traceback.tracebackapi.incident.Incident.IncidentStatus;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/** Read-only structured evidence packet exposed to the Python AI service. */
public record EvidencePacketResponse(
    UUID incidentId,
    String service,
    AnomalyKind kind,
    IncidentStatus status,
    IncidentSeverity severity,
    OffsetDateTime openedAt,
    OffsetDateTime closedAt,
    double baselineMean,
    double baselineStd,
    Double observedValue,
    OffsetDateTime windowStart,
    OffsetDateTime windowEnd,
    List<MetricEvidence> metrics,
    List<LogPatternEvidence> logPatterns) {

  public record MetricEvidence(
      String ref,
      OffsetDateTime minuteTs,
      long total,
      long failed,
      long count4xx,
      long count5xx,
      Double p50Ms,
      Double p95Ms) {}

  public record LogPatternEvidence(
      String ref,
      String templateHash,
      long count,
      String level,
      List<String> sampleMessages) {}
}
