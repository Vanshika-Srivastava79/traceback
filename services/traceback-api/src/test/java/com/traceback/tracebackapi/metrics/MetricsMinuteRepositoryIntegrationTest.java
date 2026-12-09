package com.traceback.tracebackapi.metrics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.traceback.tracebackapi.ingest.LogEvent;
import com.traceback.tracebackapi.ingest.LogEventRepository;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest
class MetricsMinuteRepositoryIntegrationTest {

  private static final OffsetDateTime MINUTE_START =
      OffsetDateTime.of(2026, 12, 9, 10, 0, 0, 0, ZoneOffset.UTC);

  @Autowired private MetricsMinuteRepository metricsMinuteRepository;
  @Autowired private LogEventRepository logEventRepository;

  @BeforeEach
  void setUp() {
    metricsMinuteRepository.deleteAll();
    logEventRepository.deleteAll();
  }

  @Test
  void aggregatesCountsAndPercentilesAndIsIdempotent() {
    logEventRepository.saveAll(
        List.of(
            event("payment-service", MINUTE_START.plusSeconds(5), "INFO", 200, 100L),
            event("payment-service", MINUTE_START.plusSeconds(15), "WARN", 404, 200L),
            event("payment-service", MINUTE_START.plusSeconds(25), "ERROR", 200, 300L),
            event("payment-service", MINUTE_START.plusSeconds(35), "INFO", 503, 400L),
            event("payment-service", MINUTE_START.plusSeconds(45), "FATAL", 504, 500L),
            // Different minute and different service must remain isolated:
            event("payment-service", MINUTE_START.plusMinutes(1).plusSeconds(10), "ERROR", 500, 999L),
            event("order-service", MINUTE_START.plusSeconds(20), "ERROR", 500, 999L)));

    OffsetDateTime minuteEnd = MINUTE_START.plusMinutes(1);
    metricsMinuteRepository.aggregateMinute("payment-service", MINUTE_START, minuteEnd);
    // Repeat aggregation to verify idempotency:
    metricsMinuteRepository.aggregateMinute("payment-service", MINUTE_START, minuteEnd);

    List<MetricsMinute> rows =
        metricsMinuteRepository.findByServiceOrderByMinuteTsAsc("payment-service");
    assertThat(rows).hasSize(1);
    MetricsMinute row = rows.get(0);
    assertThat(row.getTotal()).isEqualTo(5);
    assertThat(row.getFailed()).isEqualTo(3); // ERROR(200), INFO(503), FATAL(504)
    assertThat(row.getCount4xx()).isEqualTo(1);
    assertThat(row.getCount5xx()).isEqualTo(2);
    assertThat(row.getP50Ms()).isCloseTo(300.0, within(0.01));
    assertThat(row.getP95Ms()).isCloseTo(480.0, within(0.01));

    assertThat(metricsMinuteRepository.findByServiceOrderByMinuteTsAsc("order-service")).isEmpty();
  }

  @Test
  void keepsPercentilesNullWhenNoDurationSamplesExist() {
    logEventRepository.save(event("auth-service", MINUTE_START.plusSeconds(10), "INFO", 200, null));

    metricsMinuteRepository.aggregateMinute(
        "auth-service", MINUTE_START, MINUTE_START.plusMinutes(1));

    List<MetricsMinute> rows =
        metricsMinuteRepository.findByServiceOrderByMinuteTsAsc("auth-service");
    assertThat(rows).hasSize(1);
    assertThat(rows.get(0).getTotal()).isEqualTo(1);
    assertThat(rows.get(0).getP50Ms()).isNull();
    assertThat(rows.get(0).getP95Ms()).isNull();
  }

  private LogEvent event(
      String service, OffsetDateTime ts, String level, Integer httpStatus, Long durationMs) {
    return new LogEvent(
        UUID.randomUUID(), ts, ts, service, level, "msg", "0".repeat(64), httpStatus, durationMs, null, null);
  }
}
