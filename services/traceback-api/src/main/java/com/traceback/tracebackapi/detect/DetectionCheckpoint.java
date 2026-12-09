package com.traceback.tracebackapi.detect;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.OffsetDateTime;

/** JPA entity tracking the last completed minute processed for each service. */
@Entity
@Table(name = "detection_checkpoints")
public class DetectionCheckpoint {

  @Id
  @Column(nullable = false, length = 100)
  private String service;

  @Column(name = "last_processed_minute", nullable = false)
  private OffsetDateTime lastProcessedMinute;

  protected DetectionCheckpoint() {}

  public DetectionCheckpoint(String service, OffsetDateTime lastProcessedMinute) {
    this.service = service;
    this.lastProcessedMinute = lastProcessedMinute;
  }

  public void advanceTo(OffsetDateTime minute) {
    this.lastProcessedMinute = minute;
  }

  public String getService() {
    return service;
  }

  public OffsetDateTime getLastProcessedMinute() {
    return lastProcessedMinute;
  }
}
