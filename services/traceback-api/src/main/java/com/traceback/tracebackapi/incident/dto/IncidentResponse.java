package com.traceback.tracebackapi.incident.dto;

import com.traceback.tracebackapi.incident.Incident;
import com.traceback.tracebackapi.incident.Incident.AnomalyKind;
import com.traceback.tracebackapi.incident.Incident.IncidentSeverity;
import com.traceback.tracebackapi.incident.Incident.IncidentStatus;
import java.time.OffsetDateTime;
import java.util.UUID;

/** API response DTO representing an incident and its optional opening-minute observed value. */
public record IncidentResponse(
    UUID id,
    String service,
    AnomalyKind kind,
    IncidentStatus status,
    IncidentSeverity severity,
    OffsetDateTime openedAt,
    OffsetDateTime closedAt,
    double baselineMean,
    double baselineStd,
    Double observedValue) {

  public static IncidentResponse from(Incident incident, Double observedValue) {
    return new IncidentResponse(
        incident.getId(),
        incident.getService(),
        incident.getKind(),
        incident.getStatus(),
        incident.getSeverity(),
        incident.getOpenedAt(),
        incident.getClosedAt(),
        incident.getBaselineMean(),
        incident.getBaselineStd(),
        observedValue);
  }
}
