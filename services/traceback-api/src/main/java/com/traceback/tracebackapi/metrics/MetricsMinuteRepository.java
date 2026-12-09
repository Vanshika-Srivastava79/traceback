package com.traceback.tracebackapi.metrics;

import java.time.OffsetDateTime;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

/** Repository for aggregating and querying per-minute service metrics. */
public interface MetricsMinuteRepository
    extends JpaRepository<MetricsMinute, MetricsMinute.MetricsMinuteId> {

  /** Aggregates one completed minute for {@code service} into {@code metrics_minute} idempotently. */
  @Modifying(clearAutomatically = true, flushAutomatically = true)
  @Transactional
  @Query(
      value = """
          INSERT INTO metrics_minute
              (service, minute_ts, total, failed, count_4xx, count_5xx, p50_ms, p95_ms)
          SELECT
              :service,
              :minuteStart,
              COUNT(*),
              COUNT(*) FILTER (WHERE http_status >= 500 OR level IN ('ERROR', 'FATAL')),
              COUNT(*) FILTER (WHERE http_status BETWEEN 400 AND 499),
              COUNT(*) FILTER (WHERE http_status BETWEEN 500 AND 599),
              percentile_cont(0.5) WITHIN GROUP (ORDER BY duration_ms),
              percentile_cont(0.95) WITHIN GROUP (ORDER BY duration_ms)
          FROM log_events
          WHERE service = :service
            AND ts >= :minuteStart
            AND ts < :minuteEnd
          HAVING COUNT(*) > 0
          ON CONFLICT (service, minute_ts) DO UPDATE SET
              total = EXCLUDED.total,
              failed = EXCLUDED.failed,
              count_4xx = EXCLUDED.count_4xx,
              count_5xx = EXCLUDED.count_5xx,
              p50_ms = EXCLUDED.p50_ms,
              p95_ms = EXCLUDED.p95_ms
          """,
      nativeQuery = true)
  int aggregateMinute(
      @Param("service") String service,
      @Param("minuteStart") OffsetDateTime minuteStart,
      @Param("minuteEnd") OffsetDateTime minuteEnd);

  List<MetricsMinute> findByServiceOrderByMinuteTsAsc(String service);

  List<MetricsMinute>
      findByServiceAndMinuteTsGreaterThanEqualAndMinuteTsLessThanOrderByMinuteTsAsc(
          String service, OffsetDateTime fromInclusive, OffsetDateTime toExclusive);
}
