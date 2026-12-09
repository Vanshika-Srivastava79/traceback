package com.traceback.tracebackapi.detect;

import com.traceback.tracebackapi.detect.BaselineCalculator.BaselineStats;
import com.traceback.tracebackapi.detect.BaselineCalculator.MetricSample;
import com.traceback.tracebackapi.incident.Incident;
import com.traceback.tracebackapi.incident.Incident.AnomalyKind;
import com.traceback.tracebackapi.incident.Incident.IncidentSeverity;
import com.traceback.tracebackapi.incident.Incident.IncidentStatus;
import com.traceback.tracebackapi.incident.IncidentRepository;
import com.traceback.tracebackapi.metrics.MetricsMinute;
import com.traceback.tracebackapi.metrics.MetricsMinuteRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Deterministic anomaly detector evaluating {@code ERROR_RATE} and {@code LATENCY_P95} over
 * persisted completed-minute metrics.
 */
@Service
public class AnomalyDetector {

  private static final int OPEN_CONSECUTIVE_MINUTES = 3;
  private static final int CLOSE_CONSECUTIVE_MINUTES = 5;

  private final MetricsMinuteRepository metricsMinuteRepository;
  private final IncidentRepository incidentRepository;
  private final BaselineCalculator baselineCalculator;
  private final DetectionProperties properties;
  private final TransactionTemplate transactionTemplate;
  private final Clock clock;

  private final ConcurrentHashMap<String, Object> serviceLocks = new ConcurrentHashMap<>();
  private final ConcurrentHashMap<String, OffsetDateTime> lastEvaluatedByService =
      new ConcurrentHashMap<>();

  @Autowired
  public AnomalyDetector(
      MetricsMinuteRepository metricsMinuteRepository,
      IncidentRepository incidentRepository,
      BaselineCalculator baselineCalculator,
      DetectionProperties properties,
      PlatformTransactionManager transactionManager) {
    this(
        metricsMinuteRepository,
        incidentRepository,
        baselineCalculator,
        properties,
        new TransactionTemplate(transactionManager),
        Clock.systemUTC());
  }

  AnomalyDetector(
      MetricsMinuteRepository metricsMinuteRepository,
      IncidentRepository incidentRepository,
      BaselineCalculator baselineCalculator,
      DetectionProperties properties,
      TransactionTemplate transactionTemplate,
      Clock clock) {
    this.metricsMinuteRepository = metricsMinuteRepository;
    this.incidentRepository = incidentRepository;
    this.baselineCalculator = baselineCalculator;
    this.properties = properties;
    this.transactionTemplate = transactionTemplate;
    this.clock = clock;
  }

  /**
   * Evaluates one completed minute for {@code service} chronologically. Repeated or out-of-order
   * minutes are ignored; failed evaluations do not advance the watermark so they can be retried.
   */
  public void evaluate(String service, OffsetDateTime targetMinute) {
    if (service == null || service.isBlank()) {
      throw new IllegalArgumentException("service must not be blank");
    }
    if (targetMinute == null) {
      throw new IllegalArgumentException("targetMinute is required");
    }

    OffsetDateTime utcTarget = targetMinute.withOffsetSameInstant(ZoneOffset.UTC);
    if (!utcTarget.equals(utcTarget.truncatedTo(ChronoUnit.MINUTES))) {
      throw new IllegalArgumentException("targetMinute must be aligned to a minute boundary");
    }

    OffsetDateTime currentMinute =
        OffsetDateTime.now(clock).withOffsetSameInstant(ZoneOffset.UTC).truncatedTo(ChronoUnit.MINUTES);
    if (!utcTarget.isBefore(currentMinute)) {
      throw new IllegalArgumentException("targetMinute must be a completed minute");
    }

    Object lock = serviceLocks.computeIfAbsent(service, k -> new Object());
    synchronized (lock) {
      OffsetDateTime lastEvaluated = lastEvaluatedByService.get(service);
      if (lastEvaluated != null && !utcTarget.isAfter(lastEvaluated)) {
        return;
      }

      transactionTemplate.executeWithoutResult(
          status -> {
            evaluateKind(service, utcTarget, AnomalyKind.ERROR_RATE);
            evaluateKind(service, utcTarget, AnomalyKind.LATENCY_P95);
            if (TransactionSynchronizationManager.isSynchronizationActive()) {
              TransactionSynchronizationManager.registerSynchronization(
                  new TransactionSynchronization() {
                    @Override
                    public void afterCommit() {
                      advanceWatermark(service, utcTarget);
                    }
                  });
            }
          });

      if (!TransactionSynchronizationManager.isSynchronizationActive()) {
        advanceWatermark(service, utcTarget);
      }
    }
  }

  private void advanceWatermark(String service, OffsetDateTime utcTarget) {
    lastEvaluatedByService.merge(
        service, utcTarget, (prev, next) -> next.isAfter(prev) ? next : prev);
  }

  private void evaluateKind(String service, OffsetDateTime targetMinute, AnomalyKind kind) {
    Optional<Incident> openIncident =
        incidentRepository.findByServiceAndKindAndStatus(service, kind, IncidentStatus.OPEN);
    if (openIncident.isPresent()) {
      evaluateClose(service, targetMinute, openIncident.get());
    } else {
      evaluateOpen(service, targetMinute, kind);
    }
  }

  private void evaluateOpen(String service, OffsetDateTime targetMinute, AnomalyKind kind) {
    OffsetDateTime openStart = targetMinute.minusMinutes(OPEN_CONSECUTIVE_MINUTES - 1);
    List<MetricsMinute> window =
        metricsMinuteRepository
            .findByServiceAndMinuteTsGreaterThanEqualAndMinuteTsLessThanOrderByMinuteTsAsc(
                service, openStart, targetMinute.plusMinutes(1));

    Optional<List<Double>> openValues =
        extractContiguousValues(window, openStart, OPEN_CONSECUTIVE_MINUTES, kind, null);
    if (openValues.isEmpty()) {
      return;
    }

    OffsetDateTime baselineStart = openStart.minusMinutes(properties.getBaselineWindowMinutes());
    List<MetricsMinute> historyRows =
        metricsMinuteRepository
            .findByServiceAndMinuteTsGreaterThanEqualAndMinuteTsLessThanOrderByMinuteTsAsc(
                service, baselineStart, openStart);

    List<MetricSample> samples =
        historyRows.stream()
            .map(m -> new MetricSample(m.getTotal(), metricValue(kind, m)))
            .toList();

    Optional<BaselineStats> baselineOpt = baselineCalculator.calculate(samples);
    if (baselineOpt.isEmpty()) {
      return;
    }

    BaselineStats baseline = baselineOpt.get();
    boolean allBreaching =
        openValues.get().stream()
            .allMatch(v -> isBreaching(kind, v, baseline.mean(), baseline.stdDev()));
    if (!allBreaching) {
      return;
    }

    double triggeringValue = openValues.get().get(OPEN_CONSECUTIVE_MINUTES - 1);
    IncidentSeverity severity = computeSeverity(kind, triggeringValue, baseline.mean());
    incidentRepository.save(
        new Incident(
            UUID.randomUUID(),
            service,
            kind,
            IncidentStatus.OPEN,
            severity,
            targetMinute,
            null,
            baseline.mean(),
            baseline.stdDev()));
  }

  private void evaluateClose(String service, OffsetDateTime targetMinute, Incident openIncident) {
    OffsetDateTime closeStart = targetMinute.minusMinutes(CLOSE_CONSECUTIVE_MINUTES - 1);
    if (!closeStart.isAfter(openIncident.getOpenedAt())) {
      return;
    }

    List<MetricsMinute> window =
        metricsMinuteRepository
            .findByServiceAndMinuteTsGreaterThanEqualAndMinuteTsLessThanOrderByMinuteTsAsc(
                service, closeStart, targetMinute.plusMinutes(1));

    Optional<List<Double>> closeValues =
        extractContiguousValues(
            window,
            closeStart,
            CLOSE_CONSECUTIVE_MINUTES,
            openIncident.getKind(),
            openIncident.getOpenedAt());
    if (closeValues.isEmpty()) {
      return;
    }

    boolean allHealthy =
        closeValues.get().stream()
            .allMatch(
                v ->
                    isHealthy(
                        openIncident.getKind(),
                        v,
                        openIncident.getBaselineMean(),
                        openIncident.getBaselineStd()));
    if (allHealthy) {
      openIncident.close(targetMinute);
      incidentRepository.save(openIncident);
    }
  }

  private Optional<List<Double>> extractContiguousValues(
      List<MetricsMinute> rows,
      OffsetDateTime start,
      int expectedMinutes,
      AnomalyKind kind,
      OffsetDateTime strictlyAfter) {
    Map<Instant, MetricsMinute> byInstant =
        rows.stream()
            .collect(Collectors.toMap(m -> m.getMinuteTs().toInstant(), Function.identity()));

    int minEvents = properties.getMinEventsPerMinute();
    List<Double> values = new ArrayList<>(expectedMinutes);
    for (int i = 0; i < expectedMinutes; i++) {
      OffsetDateTime expectedTs = start.plusMinutes(i);
      if (strictlyAfter != null && !expectedTs.isAfter(strictlyAfter)) {
        return Optional.empty();
      }
      MetricsMinute m = byInstant.get(expectedTs.toInstant());
      if (m == null || m.getTotal() < minEvents) {
        return Optional.empty();
      }
      Double value = metricValue(kind, m);
      if (value == null || !Double.isFinite(value)) {
        return Optional.empty();
      }
      values.add(value);
    }
    return Optional.of(values);
  }

  private Double metricValue(AnomalyKind kind, MetricsMinute m) {
    return switch (kind) {
      case ERROR_RATE -> m.getTotal() > 0 ? (double) m.getFailed() / m.getTotal() : null;
      case LATENCY_P95 -> m.getP95Ms();
    };
  }

  private double effectiveStd(AnomalyKind kind, double mean, double std) {
    return switch (kind) {
      case ERROR_RATE -> Math.max(std, 0.02);
      case LATENCY_P95 -> Math.max(std, Math.max(0.1 * mean, 10.0));
    };
  }

  private boolean isBreaching(AnomalyKind kind, double value, double mean, double std) {
    double effStd = effectiveStd(kind, mean, std);
    return switch (kind) {
      case ERROR_RATE -> value > mean + 3.0 * effStd && value >= 0.05;
      case LATENCY_P95 -> value > mean + 3.0 * effStd && value >= 2.0 * mean && value >= 500.0;
    };
  }

  private boolean isHealthy(AnomalyKind kind, double value, double mean, double std) {
    double effStd = effectiveStd(kind, mean, std);
    return value < mean + 1.5 * effStd;
  }

  private IncidentSeverity computeSeverity(AnomalyKind kind, double value, double mean) {
    boolean critical =
        switch (kind) {
          case ERROR_RATE -> value >= 0.25 || (mean > 0.0 && value >= 5.0 * mean);
          case LATENCY_P95 -> (mean > 0.0 && value >= 5.0 * mean) || value >= 2000.0;
        };
    return critical ? IncidentSeverity.CRITICAL : IncidentSeverity.WARNING;
  }
}
