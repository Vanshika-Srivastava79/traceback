package com.traceback.tracebackapi.analysis;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.OffsetDateTime;
import java.util.UUID;

/** JPA entity storing one AI investigation result per incident in {@code analyses}. */
@Entity
@Table(name = "analyses")
public class IncidentAnalysis {

  @Id
  @Column(nullable = false, updatable = false)
  private UUID id;

  @Column(name = "incident_id", nullable = false, unique = true)
  private UUID incidentId;

  @Column(name = "created_at", nullable = false)
  private OffsetDateTime createdAt;

  @Column(nullable = false, length = 400)
  private String cause;

  @Column(nullable = false, columnDefinition = "TEXT")
  private String explanation;

  @Column(name = "evidence_json", nullable = false, columnDefinition = "TEXT")
  private String evidenceJson;

  @Column(nullable = false, columnDefinition = "TEXT")
  private String fix;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 16)
  private ConfidenceLevel confidence;

  @Column(nullable = false)
  private boolean unsure;

  @Column(nullable = false, length = 100)
  private String model;

  protected IncidentAnalysis() {}

  public IncidentAnalysis(
      UUID id,
      UUID incidentId,
      OffsetDateTime createdAt,
      String cause,
      String explanation,
      String evidenceJson,
      String fix,
      ConfidenceLevel confidence,
      boolean unsure,
      String model) {
    this.id = id;
    this.incidentId = incidentId;
    this.createdAt = createdAt;
    this.cause = cause;
    this.explanation = explanation;
    this.evidenceJson = evidenceJson;
    this.fix = fix;
    this.confidence = confidence;
    this.unsure = unsure;
    this.model = model;
  }

  public UUID getId() { return id; }
  public UUID getIncidentId() { return incidentId; }
  public OffsetDateTime getCreatedAt() { return createdAt; }
  public String getCause() { return cause; }
  public String getExplanation() { return explanation; }
  public String getEvidenceJson() { return evidenceJson; }
  public String getFix() { return fix; }
  public ConfidenceLevel getConfidence() { return confidence; }
  public boolean isUnsure() { return unsure; }
  public String getModel() { return model; }

  public enum ConfidenceLevel {
    LOW,
    MEDIUM,
    HIGH
  }
}
