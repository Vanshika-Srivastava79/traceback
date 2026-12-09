package com.traceback.tracebackapi.metrics;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/** Validates minute boundaries and triggers idempotent per-minute metrics aggregation. */
@Service
public class MetricsAggregationService {

  private final MetricsMinuteRepository metricsMinuteRepository;
  private final Clock clock;

  @Autowired
  public MetricsAggregationService(MetricsMinuteRepository metricsMinuteRepository) {
    this(metricsMinuteRepository, Clock.systemUTC());
  }

  MetricsAggregationService(MetricsMinuteRepository metricsMinuteRepository, Clock clock) {
    this.metricsMinuteRepository = metricsMinuteRepository;
    this.clock = clock;
  }

  /**
   * Aggregates one completed minute for {@code service}. Returns {@code 1} if a row was
   * written/updated, or {@code 0} if the minute had no logs.
   */
  public int aggregateCompletedMinute(String service, OffsetDateTime minuteStart) {
    if (service == null || service.isBlank()) {
      throw new IllegalArgumentException("service must not be blank");
    }
    if (minuteStart == null) {
      throw new IllegalArgumentException("minuteStart is required");
    }

    OffsetDateTime utcStart = minuteStart.withOffsetSameInstant(ZoneOffset.UTC);
    if (!utcStart.equals(utcStart.truncatedTo(ChronoUnit.MINUTES))) {
      throw new IllegalArgumentException("minuteStart must be aligned to a minute boundary");
    }

    OffsetDateTime currentMinute =
        OffsetDateTime.now(clock).withOffsetSameInstant(ZoneOffset.UTC).truncatedTo(ChronoUnit.MINUTES);
    if (!utcStart.isBefore(currentMinute)) {
      throw new IllegalArgumentException("minuteStart must be a completed minute");
    }

    return metricsMinuteRepository.aggregateMinute(service, utcStart, utcStart.plusMinutes(1));
  }
}
