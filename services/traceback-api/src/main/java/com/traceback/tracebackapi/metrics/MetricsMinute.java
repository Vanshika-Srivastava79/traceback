package com.traceback.tracebackapi.metrics;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import java.io.Serializable;
import java.time.OffsetDateTime;
import java.util.Objects;

/** JPA entity representing per-minute aggregated metrics for a service in {@code metrics_minute}. */
@Entity
@Table(name = "metrics_minute")
@IdClass(MetricsMinute.MetricsMinuteId.class)
public class MetricsMinute {

  @Id
  @Column(nullable = false, length = 100)
  private String service;

  @Id
  @Column(name = "minute_ts", nullable = false)
  private OffsetDateTime minuteTs;

  @Column(nullable = false)
  private long total;

  @Column(nullable = false)
  private long failed;

  @Column(name = "count_4xx", nullable = false)
  private long count4xx;

  @Column(name = "count_5xx", nullable = false)
  private long count5xx;

  @Column(name = "p50_ms")
  private Double p50Ms;

  @Column(name = "p95_ms")
  private Double p95Ms;

  protected MetricsMinute() {}

  public String getService() { return service; }
  public OffsetDateTime getMinuteTs() { return minuteTs; }
  public long getTotal() { return total; }
  public long getFailed() { return failed; }
  public long getCount4xx() { return count4xx; }
  public long getCount5xx() { return count5xx; }
  public Double getP50Ms() { return p50Ms; }
  public Double getP95Ms() { return p95Ms; }

  /** Composite primary key for {@link MetricsMinute}. */
  public static class MetricsMinuteId implements Serializable {
    private String service;
    private OffsetDateTime minuteTs;

    public MetricsMinuteId() {}

    public MetricsMinuteId(String service, OffsetDateTime minuteTs) {
      this.service = service;
      this.minuteTs = minuteTs;
    }

    @Override
    public boolean equals(Object o) {
      if (this == o) return true;
      if (!(o instanceof MetricsMinuteId that)) return false;
      return Objects.equals(service, that.service)
          && Objects.equals(minuteTs != null ? minuteTs.toInstant() : null,
              that.minuteTs != null ? that.minuteTs.toInstant() : null);
    }

    @Override
    public int hashCode() {
      return Objects.hash(service, minuteTs != null ? minuteTs.toInstant() : null);
    }
  }
}
