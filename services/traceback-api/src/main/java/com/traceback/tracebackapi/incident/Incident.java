package com.traceback.tracebackapi.incident;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.OffsetDateTime;
import java.util.UUID;

/** JPA entity representing a detected anomaly incident in {@code incidents}. */
@Entity
@Table(name = "incidents")
public class Incident {

  @Id
  @Column(nullable = false, updatable = false)
  private UUID id;

  @Column(nullable = false, length = 100)
  private String service;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 32)
  private AnomalyKind kind;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 16)
  private IncidentStatus status;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 16)
  private IncidentSeverity severity;

  @Column(name = "opened_at", nullable = false)
  private OffsetDateTime openedAt;

  @Column(name = "closed_at")
  private OffsetDateTime closedAt;

  @Column(name = "baseline_mean", nullable = false)
  private double baselineMean;

  @Column(name = "baseline_std", nullable = false)
  private double baselineStd;

  protected Incident() {}

  public Incident(
      UUID id,
      String service,
      AnomalyKind kind,
      IncidentStatus status,
      IncidentSeverity severity,
      OffsetDateTime openedAt,
      OffsetDateTime closedAt,
      double baselineMean,
      double baselineStd) {
    this.id = id;
    this.service = service;
    this.kind = kind;
    this.status = status;
    this.severity = severity;
    this.openedAt = openedAt;
    this.closedAt = closedAt;
    this.baselineMean = baselineMean;
    this.baselineStd = baselineStd;
  }

  public void close(OffsetDateTime closedAt) {
    if (closedAt == null) {
      throw new IllegalArgumentException("closedAt is required");
    }
    this.status = IncidentStatus.CLOSED;
    this.closedAt = closedAt;
  }

  public UUID getId() { return id; }
  public String getService() { return service; }
  public AnomalyKind getKind() { return kind; }
  public IncidentStatus getStatus() { return status; }
  public IncidentSeverity getSeverity() { return severity; }
  public OffsetDateTime getOpenedAt() { return openedAt; }
  public OffsetDateTime getClosedAt() { return closedAt; }
  public double getBaselineMean() { return baselineMean; }
  public double getBaselineStd() { return baselineStd; }

  public enum AnomalyKind {
    ERROR_RATE,
    LATENCY_P95
  }

  public enum IncidentStatus {
    OPEN,
    CLOSED
  }

  public enum IncidentSeverity {
    WARNING,
    CRITICAL
  }
}
