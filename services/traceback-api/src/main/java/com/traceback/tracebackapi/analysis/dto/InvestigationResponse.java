package com.traceback.tracebackapi.analysis.dto;

import com.traceback.tracebackapi.analysis.IncidentAnalysis;
import com.traceback.tracebackapi.analysis.IncidentAnalysis.ConfidenceLevel;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/** API response DTO for an incident investigation returned to the dashboard. */
public record InvestigationResponse(
    UUID id,
    UUID incidentId,
    OffsetDateTime createdAt,
    String cause,
    String explanation,
    List<EvidenceRef> evidence,
    String fix,
    ConfidenceLevel confidence,
    boolean unsure,
    String model,
    boolean cached) {

  public static InvestigationResponse from(
      IncidentAnalysis analysis, List<EvidenceRef> evidence, boolean cached) {
    return new InvestigationResponse(
        analysis.getId(),
        analysis.getIncidentId(),
        analysis.getCreatedAt(),
        analysis.getCause(),
        analysis.getExplanation(),
        evidence,
        analysis.getFix(),
        analysis.getConfidence(),
        analysis.isUnsure(),
        analysis.getModel(),
        cached);
  }

  /** Single evidence citation returned by the AI investigation service. */
  public record EvidenceRef(String type, String ref, String note) {}
}
