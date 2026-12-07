package com.traceback.tracebackapi.ingest;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.OffsetDateTime;
import java.util.UUID;

/** JPA entity representing a single ingested log event in {@code log_events}. */
@Entity
@Table(name = "log_events")
public class LogEvent {

  @Id
  @Column(nullable = false, updatable = false)
  private UUID id;

  @Column(name = "received_at", nullable = false)
  private OffsetDateTime receivedAt;

  @Column(name = "ts", nullable = false)
  private OffsetDateTime ts;

  @Column(nullable = false, length = 100)
  private String service;

  @Column(nullable = false, length = 16)
  private String level;

  @Column(nullable = false, length = 8192)
  private String message;

  @Column(name = "template_hash", length = 64)
  private String templateHash;

  @Column(name = "http_status")
  private Integer httpStatus;

  @Column(name = "duration_ms")
  private Long durationMs;

  @Column(name = "trace_id", length = 128)
  private String traceId;

  @Column(length = 64)
  private String version;

  protected LogEvent() {}

  public LogEvent(
      UUID id,
      OffsetDateTime receivedAt,
      OffsetDateTime ts,
      String service,
      String level,
      String message,
      String templateHash,
      Integer httpStatus,
      Long durationMs,
      String traceId,
      String version) {
    this.id = id;
    this.receivedAt = receivedAt;
    this.ts = ts;
    this.service = service;
    this.level = level;
    this.message = message;
    this.templateHash = templateHash;
    this.httpStatus = httpStatus;
    this.durationMs = durationMs;
    this.traceId = traceId;
    this.version = version;
  }

  public UUID getId() { return id; }
  public OffsetDateTime getReceivedAt() { return receivedAt; }
  public OffsetDateTime getTs() { return ts; }
  public String getService() { return service; }
  public String getLevel() { return level; }
  public String getMessage() { return message; }
  public String getTemplateHash() { return templateHash; }
  public Integer getHttpStatus() { return httpStatus; }
  public Long getDurationMs() { return durationMs; }
  public String getTraceId() { return traceId; }
  public String getVersion() { return version; }
}
