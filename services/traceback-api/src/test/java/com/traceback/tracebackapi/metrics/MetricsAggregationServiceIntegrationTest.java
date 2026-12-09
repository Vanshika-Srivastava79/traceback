package com.traceback.tracebackapi.metrics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import com.traceback.tracebackapi.ingest.LogEvent;
import com.traceback.tracebackapi.ingest.LogEventRepository;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest
class MetricsAggregationServiceIntegrationTest {

  @Autowired private MetricsAggregationService aggregationService;
  @Autowired private MetricsMinuteRepository metricsMinuteRepository;
  @Autowired private LogEventRepository logEventRepository;

  private OffsetDateTime completedMinute;

  @BeforeEach
  void setUp() {
    metricsMinuteRepository.deleteAll();
    logEventRepository.deleteAll();
    completedMinute =
        OffsetDateTime.now(ZoneOffset.UTC).truncatedTo(ChronoUnit.MINUTES).minusMinutes(2);
  }

  @Test
  void aggregatesCompletedMinuteAndUpdatesIdempotently() {
    logEventRepository.saveAll(
        List.of(
            event("payment-service", completedMinute.plusSeconds(10), "INFO", 200, 100L),
            event("payment-service", completedMinute.plusSeconds(20), "ERROR", 500, 300L),
            event("order-service", completedMinute.plusSeconds(20), "ERROR", 500, 999L),
            event("payment-service", completedMinute.minusMinutes(1).plusSeconds(5), "INFO", 200, 50L)));

    int first = aggregationService.aggregateCompletedMinute("payment-service", completedMinute);
    assertThat(first).isEqualTo(1);

    // Add one more late-arriving log in the same minute and re-aggregate
    logEventRepository.save(
        event("payment-service", completedMinute.plusSeconds(40), "WARN", 404, 200L));
    int second = aggregationService.aggregateCompletedMinute("payment-service", completedMinute);
    assertThat(second).isEqualTo(1);

    List<MetricsMinute> rows =
        metricsMinuteRepository.findByServiceOrderByMinuteTsAsc("payment-service");
    assertThat(rows).hasSize(1);
    MetricsMinute row = rows.get(0);
    assertThat(row.getTotal()).isEqualTo(3);
    assertThat(row.getFailed()).isEqualTo(1);
    assertThat(row.getCount4xx()).isEqualTo(1);
    assertThat(row.getCount5xx()).isEqualTo(1);
    assertThat(row.getP50Ms()).isCloseTo(200.0, within(0.01));
    assertThat(row.getP95Ms()).isCloseTo(290.0, within(0.01));

    assertThat(metricsMinuteRepository.findByServiceOrderByMinuteTsAsc("order-service")).isEmpty();
  }

  @Test
  void skipsEmptyMinuteWithoutCreatingRow() {
    int updated = aggregationService.aggregateCompletedMinute("payment-service", completedMinute);

    assertThat(updated).isZero();
    assertThat(metricsMinuteRepository.findAll()).isEmpty();
  }

  @Test
  void rejectsUnalignedCurrentAndFutureMinutes() {
    OffsetDateTime currentMinute =
        OffsetDateTime.now(ZoneOffset.UTC).truncatedTo(ChronoUnit.MINUTES);

    assertThatThrownBy(
            () ->
                aggregationService.aggregateCompletedMinute(
                    "payment-service", completedMinute.plusSeconds(15)))
        .isInstanceOf(IllegalArgumentException.class);

    assertThatThrownBy(
            () -> aggregationService.aggregateCompletedMinute("payment-service", currentMinute))
        .isInstanceOf(IllegalArgumentException.class);

    assertThatThrownBy(
            () ->
                aggregationService.aggregateCompletedMinute(
                    "payment-service", currentMinute.plusMinutes(1)))
        .isInstanceOf(IllegalArgumentException.class);
  }

  private LogEvent event(
      String service, OffsetDateTime ts, String level, Integer httpStatus, Long durationMs) {
    return new LogEvent(
        UUID.randomUUID(), ts, ts, service, level, "msg", "0".repeat(64), httpStatus, durationMs, null, null);
  }
}
