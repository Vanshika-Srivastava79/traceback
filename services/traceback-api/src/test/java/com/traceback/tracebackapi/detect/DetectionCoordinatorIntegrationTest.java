package com.traceback.tracebackapi.detect;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import com.traceback.tracebackapi.ingest.LogEvent;
import com.traceback.tracebackapi.ingest.LogEventRepository;
import com.traceback.tracebackapi.incident.Incident;
import com.traceback.tracebackapi.incident.Incident.IncidentStatus;
import com.traceback.tracebackapi.incident.IncidentRepository;
import com.traceback.tracebackapi.metrics.MetricsAggregationService;
import com.traceback.tracebackapi.metrics.MetricsMinute;
import com.traceback.tracebackapi.metrics.MetricsMinuteRepository;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.ApplicationContext;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest
class DetectionCoordinatorIntegrationTest {

  private static final OffsetDateTime T0 =
      OffsetDateTime.now(ZoneOffset.UTC).truncatedTo(ChronoUnit.MINUTES).minusHours(2);

  @Autowired private ApplicationContext applicationContext;
  @Autowired private LogEventRepository logEventRepository;
  @Autowired private DetectionCheckpointRepository checkpointRepository;
  @Autowired private MetricsMinuteRepository metricsMinuteRepository;
  @Autowired private MetricsAggregationService aggregationService;
  @Autowired private IncidentRepository incidentRepository;
  @Autowired private PlatformTransactionManager transactionManager;

  private DetectionProperties properties;

  @BeforeEach
  void setUp() {
    incidentRepository.deleteAll();
    checkpointRepository.deleteAll();
    metricsMinuteRepository.deleteAll();
    logEventRepository.deleteAll();
    properties = new DetectionProperties();
    properties.setBaselineWindowMinutes(10);
    properties.setMinHistoryMinutes(5);
    properties.setMinEventsPerMinute(20);
    properties.setMaxCatchUpMinutes(1440);
  }

  private AnomalyDetector newDetector(Clock clock) {
    return new AnomalyDetector(
        metricsMinuteRepository,
        incidentRepository,
        new BaselineCalculator(properties),
        properties,
        new TransactionTemplate(transactionManager),
        clock);
  }

  private DetectionCoordinator newCoordinator(
      DetectionCheckpointRepository cpRepo, AnomalyDetector detector, Clock clock) {
    return new DetectionCoordinator(
        logEventRepository,
        cpRepo,
        aggregationService,
        detector,
        properties,
        new TransactionTemplate(transactionManager),
        clock);
  }

  @Test
  void processesMultipleServicesChronologicallyAndSkipsCurrentIncompleteMinute() {
    Clock clock = Clock.fixed(T0.plusMinutes(10).plusSeconds(30).toInstant(), ZoneOffset.UTC);
    // Seed 3 minutes for service-a (< minHistoryMinutes=5) plus 1 log in current incomplete minute T0+10
    for (int m = 7; m <= 10; m++) {
      seedLogs("service-a", T0.plusMinutes(m), 25, 0);
    }
    seedLogs("service-b", T0.plusMinutes(8), 25, 0);
    seedLogs("service-b", T0.plusMinutes(9), 25, 0);

    DetectionCoordinator coordinator = newCoordinator(checkpointRepository, newDetector(clock), clock);
    coordinator.runOnce();

    assertThat(checkpointRepository.findById("service-a").orElseThrow().getLastProcessedMinute().toInstant())
        .isEqualTo(T0.plusMinutes(9).toInstant());
    assertThat(checkpointRepository.findById("service-b").orElseThrow().getLastProcessedMinute().toInstant())
        .isEqualTo(T0.plusMinutes(9).toInstant());
    assertThat(metricsMinuteRepository.findByServiceOrderByMinuteTsAsc("service-a"))
        .extracting(m -> m.getMinuteTs().toInstant())
        .containsExactly(
            T0.plusMinutes(7).toInstant(),
            T0.plusMinutes(8).toInstant(),
            T0.plusMinutes(9).toInstant());
    assertThat(incidentRepository.findAll()).isEmpty();
  }

  @Test
  void recoversFromPersistedCheckpointAfterRestartHandlesEmptyMinutesAndIsIdempotent() {
    seedHealthyMinutes("service-r", T0, 5);
    checkpointRepository.save(new DetectionCheckpoint("service-r", T0.plusMinutes(4)));

    // 3 breaching minutes (T0+5..T0+7) followed by empty minute T0+8
    for (int m = 5; m <= 7; m++) {
      seedLogs("service-r", T0.plusMinutes(m), 25, 10);
    }

    Clock clock = Clock.fixed(T0.plusMinutes(9).plusSeconds(5).toInstant(), ZoneOffset.UTC);
    // Brand-new coordinator and detector simulate an application restart (empty in-memory watermark)
    DetectionCoordinator restarted =
        newCoordinator(checkpointRepository, newDetector(clock), clock);

    restarted.runOnce();
    restarted.runOnce(); // Repeated run must be idempotent

    assertThat(checkpointRepository.findById("service-r").orElseThrow().getLastProcessedMinute().toInstant())
        .isEqualTo(T0.plusMinutes(8).toInstant());
    List<MetricsMinute> rows = metricsMinuteRepository.findByServiceOrderByMinuteTsAsc("service-r");
    assertThat(rows).hasSize(8); // 5 baseline + 3 breaching; T0+8 empty minute must NOT create a metrics row
    assertThat(rows).noneMatch(m -> m.getMinuteTs().toInstant().equals(T0.plusMinutes(8).toInstant()));
    List<Incident> incidents = incidentRepository.findAll();
    assertThat(incidents).hasSize(1);
    assertThat(incidents.get(0).getOpenedAt().toInstant()).isEqualTo(T0.plusMinutes(7).toInstant());
  }

  @Test
  void missingMinutesResetCloseStreakInsteadOfCountingAsHealthy() {
    seedHealthyMinutes("service-gap", T0, 5);
    checkpointRepository.save(new DetectionCheckpoint("service-gap", T0.plusMinutes(4)));
    for (int m = 5; m <= 7; m++) {
      seedLogs("service-gap", T0.plusMinutes(m), 25, 10);
    }
    // 3 healthy, 1 missing (T0+11), 4 healthy (T0+12..T0+15) -> must remain OPEN
    for (int m = 8; m <= 10; m++) {
      seedLogs("service-gap", T0.plusMinutes(m), 25, 0);
    }
    for (int m = 12; m <= 15; m++) {
      seedLogs("service-gap", T0.plusMinutes(m), 25, 0);
    }

    Clock clock = Clock.fixed(T0.plusMinutes(16).toInstant(), ZoneOffset.UTC);
    newCoordinator(checkpointRepository, newDetector(clock), clock).runOnce();

    List<Incident> incidents = incidentRepository.findAll();
    assertThat(incidents).hasSize(1);
    assertThat(incidents.get(0).getStatus()).isEqualTo(IncidentStatus.OPEN);
  }

  @Test
  void respectsMaxCatchUpMinutesOnInitialRunWithoutCheckpoint() {
    properties.setMaxCatchUpMinutes(3);
    for (int m = 0; m < 5; m++) {
      seedLogs("service-cap", T0.plusMinutes(m), 25, 0);
    }

    Clock clock = Clock.fixed(T0.plusMinutes(5).toInstant(), ZoneOffset.UTC);
    newCoordinator(checkpointRepository, newDetector(clock), clock).runOnce();

    assertThat(metricsMinuteRepository.findByServiceOrderByMinuteTsAsc("service-cap"))
        .extracting(m -> m.getMinuteTs().toInstant())
        .containsExactly(
            T0.plusMinutes(2).toInstant(),
            T0.plusMinutes(3).toInstant(),
            T0.plusMinutes(4).toInstant());
    assertThat(checkpointRepository.findById("service-cap").orElseThrow().getLastProcessedMinute().toInstant())
        .isEqualTo(T0.plusMinutes(4).toInstant());
  }

  @Test
  void rollsBackIncidentAndWatermarkOnCheckpointFailureIsolatesServicesAndRetriesCleanly() {
    seedHealthyMinutes("service-fail", T0, 5);
    checkpointRepository.save(new DetectionCheckpoint("service-fail", T0.plusMinutes(4)));
    for (int m = 5; m <= 7; m++) {
      seedLogs("service-fail", T0.plusMinutes(m), 25, 10);
    }

    seedLogs("service-ok", T0.plusMinutes(7), 25, 0);
    checkpointRepository.save(new DetectionCheckpoint("service-ok", T0.plusMinutes(6)));

    AtomicBoolean failTargetCheckpoint = new AtomicBoolean(true);
    DetectionCheckpointRepository proxyRepo =
        (DetectionCheckpointRepository)
            Proxy.newProxyInstance(
                DetectionCheckpointRepository.class.getClassLoader(),
                new Class<?>[] {DetectionCheckpointRepository.class},
                (proxy, method, args) -> {
                  if ("save".equals(method.getName())
                      && failTargetCheckpoint.get()
                      && args[0] instanceof DetectionCheckpoint cp
                      && "service-fail".equals(cp.getService())
                      && cp.getLastProcessedMinute().toInstant().equals(T0.plusMinutes(7).toInstant())) {
                    throw new RuntimeException("simulated checkpoint persistence failure");
                  }
                  try {
                    return method.invoke(checkpointRepository, args);
                  } catch (InvocationTargetException ex) {
                    throw ex.getTargetException();
                  }
                });

    Clock clock = Clock.fixed(T0.plusMinutes(8).toInstant(), ZoneOffset.UTC);
    AnomalyDetector sameDetector = newDetector(clock);
    DetectionCoordinator coordinator = newCoordinator(proxyRepo, sameDetector, clock);

    coordinator.runOnce();

    // service-ok succeeded despite service-fail throwing
    assertThat(checkpointRepository.findById("service-ok").orElseThrow().getLastProcessedMinute().toInstant())
        .isEqualTo(T0.plusMinutes(7).toInstant());
    // service-fail stayed at T0+6 and its T0+7 incident was rolled back
    assertThat(checkpointRepository.findById("service-fail").orElseThrow().getLastProcessedMinute().toInstant())
        .isEqualTo(T0.plusMinutes(6).toInstant());
    assertThat(incidentRepository.findAll()).isEmpty();

    // Clear fault and retry with the SAME AnomalyDetector instance -> watermark did not advance, so retry succeeds!
    failTargetCheckpoint.set(false);
    coordinator.runOnce();

    assertThat(checkpointRepository.findById("service-fail").orElseThrow().getLastProcessedMinute().toInstant())
        .isEqualTo(T0.plusMinutes(7).toInstant());
    assertThat(incidentRepository.findAll()).hasSize(1);
  }

  @Test
  void schedulingIsDisabledInTestsAndEnabledViaProperty() {
    assertThat(applicationContext.getBeansOfType(DetectionScheduler.class)).isEmpty();

    new ApplicationContextRunner()
        .withUserConfiguration(DetectionScheduler.class)
        .withBean(DetectionCoordinator.class, () -> mock(DetectionCoordinator.class))
        .withPropertyValues("traceback.detect.scheduling-enabled=true")
        .run(ctx -> assertThat(ctx).hasSingleBean(DetectionScheduler.class));
  }

  private void seedHealthyMinutes(String service, OffsetDateTime start, int minutes) {
    for (int m = 0; m < minutes; m++) {
      OffsetDateTime ts = start.plusMinutes(m);
      jdbcTemplateInsertMetric(service, ts);
    }
  }

  @Autowired private org.springframework.jdbc.core.JdbcTemplate jdbcTemplate;

  private void jdbcTemplateInsertMetric(String service, OffsetDateTime minuteTs) {
    jdbcTemplate.update(
        """
        INSERT INTO metrics_minute (service, minute_ts, total, failed, count_4xx, count_5xx, p50_ms, p95_ms)
        VALUES (?, ?, 25, 0, 0, 0, 50.0, 50.0)
        """,
        service,
        minuteTs);
  }

  private void seedLogs(String service, OffsetDateTime minuteStart, int total, int errors) {
    List<LogEvent> batch = new ArrayList<>(total);
    for (int i = 0; i < total; i++) {
      boolean isError = i < errors;
      OffsetDateTime ts = minuteStart.plusSeconds(i % 50);
      batch.add(
          new LogEvent(
              UUID.randomUUID(),
              ts,
              ts,
              service,
              isError ? "ERROR" : "INFO",
              isError ? "failure" : "ok",
              "0".repeat(64),
              isError ? 500 : 200,
              50L,
              null,
              null));
    }
    logEventRepository.saveAll(batch);
  }
}
