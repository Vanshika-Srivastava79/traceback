package com.traceback.tracebackapi.detect;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.traceback.tracebackapi.incident.Incident;
import com.traceback.tracebackapi.incident.Incident.AnomalyKind;
import com.traceback.tracebackapi.incident.Incident.IncidentSeverity;
import com.traceback.tracebackapi.incident.Incident.IncidentStatus;
import com.traceback.tracebackapi.incident.IncidentRepository;
import com.traceback.tracebackapi.metrics.MetricsMinuteRepository;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest
class AnomalyDetectorIntegrationTest {

  private static final OffsetDateTime T0 =
      OffsetDateTime.of(2026, 12, 9, 10, 0, 0, 0, ZoneOffset.UTC);
  private static final Clock FIXED_CLOCK =
      Clock.fixed(T0.plusHours(2).toInstant(), ZoneOffset.UTC);

  @Autowired private MetricsMinuteRepository metricsMinuteRepository;
  @Autowired private IncidentRepository incidentRepository;
  @Autowired private PlatformTransactionManager transactionManager;
  @Autowired private JdbcTemplate jdbcTemplate;

  private DetectionProperties properties;
  private AnomalyDetector detector;

  @BeforeEach
  void setUp() {
    incidentRepository.deleteAll();
    metricsMinuteRepository.deleteAll();
    properties = new DetectionProperties();
    properties.setBaselineWindowMinutes(10);
    properties.setMinHistoryMinutes(5);
    properties.setMinEventsPerMinute(20);
    detector = newDetector(incidentRepository);
  }

  private AnomalyDetector newDetector(IncidentRepository repo) {
    return new AnomalyDetector(
        metricsMinuteRepository,
        repo,
        new BaselineCalculator(properties),
        properties,
        new TransactionTemplate(transactionManager),
        FIXED_CLOCK);
  }

  @Test
  void opensErrorRateIncidentAfterThreeConsecutiveBreachesAndClosesAfterFiveHealthyMinutes() {
    seedZeroBaseline("payment-service", T0, 5);
    // 1 and 2 breaches do not open
    insertMetric("payment-service", T0.plusMinutes(5), 100, 10, 50.0);
    detector.evaluate("payment-service", T0.plusMinutes(5));
    assertThat(incidentRepository.findAll()).isEmpty();

    insertMetric("payment-service", T0.plusMinutes(6), 100, 10, 50.0);
    detector.evaluate("payment-service", T0.plusMinutes(6));
    assertThat(incidentRepository.findAll()).isEmpty();

    // 3rd breach opens WARNING incident (10% < 25%, mean=0)
    insertMetric("payment-service", T0.plusMinutes(7), 100, 10, 50.0);
    detector.evaluate("payment-service", T0.plusMinutes(7));

    List<Incident> incidents = incidentRepository.findByServiceOrderByOpenedAtDesc("payment-service");
    assertThat(incidents).hasSize(1);
    Incident opened = incidents.get(0);
    assertThat(opened.getKind()).isEqualTo(AnomalyKind.ERROR_RATE);
    assertThat(opened.getStatus()).isEqualTo(IncidentStatus.OPEN);
    assertThat(opened.getSeverity()).isEqualTo(IncidentSeverity.WARNING);
    assertThat(opened.getBaselineMean()).isZero();
    assertThat(opened.getBaselineStd()).isZero();

    // Re-evaluating same minute or out-of-order past minute is a no-op; another breach does not duplicate
    detector.evaluate("payment-service", T0.plusMinutes(7));
    detector.evaluate("payment-service", T0.plusMinutes(6));
    insertMetric("payment-service", T0.plusMinutes(8), 100, 30, 50.0);
    detector.evaluate("payment-service", T0.plusMinutes(8));
    assertThat(incidentRepository.findAll()).hasSize(1);

    // 4 healthy minutes strictly after openedAt do not close
    for (int i = 9; i <= 12; i++) {
      insertMetric("payment-service", T0.plusMinutes(i), 100, 0, 50.0);
      detector.evaluate("payment-service", T0.plusMinutes(i));
      assertThat(incidentRepository.findById(opened.getId()).orElseThrow().getStatus())
          .isEqualTo(IncidentStatus.OPEN);
    }

    // 5th consecutive healthy minute closes
    insertMetric("payment-service", T0.plusMinutes(13), 100, 0, 50.0);
    detector.evaluate("payment-service", T0.plusMinutes(13));
    Incident closed = incidentRepository.findById(opened.getId()).orElseThrow();
    assertThat(closed.getStatus()).isEqualTo(IncidentStatus.CLOSED);
    assertThat(closed.getClosedAt()).isEqualTo(T0.plusMinutes(13));
  }

  @Test
  void opensCriticalLatencyP95IncidentWithZeroBaseline() {
    for (int i = 0; i < 5; i++) {
      insertMetric("checkout-service", T0.plusMinutes(i), 50, 0, 0.0);
    }
    for (int i = 5; i < 8; i++) {
      insertMetric("checkout-service", T0.plusMinutes(i), 50, 0, 2100.0);
      detector.evaluate("checkout-service", T0.plusMinutes(i));
    }

    List<Incident> incidents = incidentRepository.findByServiceOrderByOpenedAtDesc("checkout-service");
    assertThat(incidents).hasSize(1);
    assertThat(incidents.get(0).getKind()).isEqualTo(AnomalyKind.LATENCY_P95);
    assertThat(incidents.get(0).getSeverity()).isEqualTo(IncidentSeverity.CRITICAL);
  }

  @Test
  void resetsOpenAndCloseStreaksOnMissingAndLowTrafficMinutes() {
    seedZeroBaseline("auth-service", T0, 5);
    // 2 breaches, then 1 low-traffic minute (<20), then 2 breaches -> must NOT open
    insertMetric("auth-service", T0.plusMinutes(5), 50, 10, 50.0);
    insertMetric("auth-service", T0.plusMinutes(6), 50, 10, 50.0);
    insertMetric("auth-service", T0.plusMinutes(7), 19, 10, 50.0);
    insertMetric("auth-service", T0.plusMinutes(8), 50, 10, 50.0);
    insertMetric("auth-service", T0.plusMinutes(9), 50, 10, 50.0);
    for (int i = 5; i <= 9; i++) {
      detector.evaluate("auth-service", T0.plusMinutes(i));
    }
    assertThat(incidentRepository.findAll()).isEmpty();

    // Add 5 healthy minutes to clear the rolling baseline, then 3 consecutive breaches at 15..17
    for (int i = 10; i <= 14; i++) {
      insertMetric("auth-service", T0.plusMinutes(i), 50, 0, 50.0);
      detector.evaluate("auth-service", T0.plusMinutes(i));
    }
    for (int i = 15; i <= 17; i++) {
      insertMetric("auth-service", T0.plusMinutes(i), 50, 20, 50.0);
      detector.evaluate("auth-service", T0.plusMinutes(i));
    }
    Incident opened = incidentRepository.findAll().get(0);
    assertThat(opened.getSeverity()).isEqualTo(IncidentSeverity.CRITICAL); // 40% >= 25%

    // 3 healthy minutes, then 1 missing minute (skip 21), then 4 healthy minutes -> must NOT close
    for (int i = 18; i <= 20; i++) {
      insertMetric("auth-service", T0.plusMinutes(i), 50, 0, 50.0);
      detector.evaluate("auth-service", T0.plusMinutes(i));
    }
    for (int i = 22; i <= 25; i++) {
      insertMetric("auth-service", T0.plusMinutes(i), 50, 0, 50.0);
      detector.evaluate("auth-service", T0.plusMinutes(i));
    }
    assertThat(incidentRepository.findById(opened.getId()).orElseThrow().getStatus())
        .isEqualTo(IncidentStatus.OPEN);
  }

  @Test
  void excludesOpeningWindowFromBaselineAndUsesFrozenBaselineWhenClosing() {
    // Seed 5% error rate baseline (mean=0.05, std=0.0 -> threshold > 0.11).
    // Include null p95 and low-traffic row in history; neither breaks valid count of 5.
    for (int i = 0; i < 5; i++) {
      insertMetric("billing-service", T0.plusMinutes(i), 100, 5, null);
    }
    insertMetric("billing-service", T0.plusMinutes(5), 10, 9, null); // low traffic, excluded

    // 3 breaching minutes at 20% error rate (if included in baseline, std would spike and mask breach)
    for (int i = 6; i < 9; i++) {
      insertMetric("billing-service", T0.plusMinutes(i), 100, 20, null);
      detector.evaluate("billing-service", T0.plusMinutes(i));
    }
    Incident opened = incidentRepository.findAll().get(0);
    assertThat(opened.getBaselineMean()).isEqualTo(0.05);

    // Frozen baseline close threshold: < 0.05 + 1.5 * 0.02 = 0.08.
    // Value 0.07 is healthy against frozen baseline and closes after 5 minutes.
    for (int i = 9; i < 14; i++) {
      insertMetric("billing-service", T0.plusMinutes(i), 100, 7, null);
      detector.evaluate("billing-service", T0.plusMinutes(i));
    }
    assertThat(incidentRepository.findById(opened.getId()).orElseThrow().getStatus())
        .isEqualTo(IncidentStatus.CLOSED);
  }

  @Test
  void preventsDetectionWithInsufficientHistory() {
    seedZeroBaseline("new-service", T0, 4); // < minHistoryMinutes (5)
    for (int i = 4; i < 7; i++) {
      insertMetric("new-service", T0.plusMinutes(i), 50, 25, 1000.0);
      detector.evaluate("new-service", T0.plusMinutes(i));
    }
    assertThat(incidentRepository.findAll()).isEmpty();
  }

  @Test
  void allowsRetryAfterFailedEvaluationAndEnforcesDatabaseUniqueOpenConstraint() {
    seedZeroBaseline("retry-service", T0, 5);
    for (int i = 5; i < 8; i++) {
      insertMetric("retry-service", T0.plusMinutes(i), 50, 10, 50.0);
    }

    AtomicBoolean failSave = new AtomicBoolean(true);
    IncidentRepository failingRepo =
        (IncidentRepository)
            Proxy.newProxyInstance(
                IncidentRepository.class.getClassLoader(),
                new Class<?>[] {IncidentRepository.class},
                (proxy, method, args) -> {
                  if ("save".equals(method.getName()) && failSave.get()) {
                    throw new RuntimeException("transient failure");
                  }
                  try {
                    return method.invoke(incidentRepository, args);
                  } catch (InvocationTargetException e) {
                    throw e.getTargetException();
                  }
                });
    AnomalyDetector failingDetector = newDetector(failingRepo);

    failingDetector.evaluate("retry-service", T0.plusMinutes(5));
    failingDetector.evaluate("retry-service", T0.plusMinutes(6));
    assertThatThrownBy(() -> failingDetector.evaluate("retry-service", T0.plusMinutes(7)))
        .isInstanceOf(RuntimeException.class);
    assertThat(incidentRepository.findAll()).isEmpty();

    // Retry the exact same targetMinute after transient failure clears -> succeeds
    failSave.set(false);
    failingDetector.evaluate("retry-service", T0.plusMinutes(7));
    assertThat(incidentRepository.findAll()).hasSize(1);

    // Database partial unique index rejects a second OPEN incident for same (service, kind)
    Incident duplicate =
        new Incident(
            UUID.randomUUID(),
            "retry-service",
            AnomalyKind.ERROR_RATE,
            IncidentStatus.OPEN,
            IncidentSeverity.WARNING,
            T0.plusMinutes(8),
            null,
            0.0,
            0.0);
    assertThatThrownBy(() -> incidentRepository.saveAndFlush(duplicate))
        .isInstanceOf(DataIntegrityViolationException.class);
  }

  private void seedZeroBaseline(String service, OffsetDateTime start, int minutes) {
    for (int i = 0; i < minutes; i++) {
      insertMetric(service, start.plusMinutes(i), 50, 0, 50.0);
    }
  }

  private void insertMetric(
      String service, OffsetDateTime minuteTs, long total, long failed, Double p95Ms) {
    jdbcTemplate.update(
        """
        INSERT INTO metrics_minute (service, minute_ts, total, failed, count_4xx, count_5xx, p50_ms, p95_ms)
        VALUES (?, ?, ?, ?, 0, ?, ?, ?)
        """,
        service,
        minuteTs,
        total,
        failed,
        failed,
        p95Ms,
        p95Ms);
  }
}
