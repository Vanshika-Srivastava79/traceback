package com.traceback.tracebackapi.detect;

import com.traceback.tracebackapi.ingest.LogEventRepository;
import com.traceback.tracebackapi.metrics.MetricsAggregationService;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Coordinates chronological per-service metrics aggregation, anomaly detection, and checkpoint
 * advancement across completed minutes.
 */
@Service
public class DetectionCoordinator {

  private static final Logger log = LoggerFactory.getLogger(DetectionCoordinator.class);

  private final LogEventRepository logEventRepository;
  private final DetectionCheckpointRepository checkpointRepository;
  private final MetricsAggregationService aggregationService;
  private final AnomalyDetector anomalyDetector;
  private final DetectionProperties properties;
  private final TransactionTemplate transactionTemplate;
  private final Clock clock;

  @Autowired
  public DetectionCoordinator(
      LogEventRepository logEventRepository,
      DetectionCheckpointRepository checkpointRepository,
      MetricsAggregationService aggregationService,
      AnomalyDetector anomalyDetector,
      DetectionProperties properties,
      PlatformTransactionManager transactionManager) {
    this(
        logEventRepository,
        checkpointRepository,
        aggregationService,
        anomalyDetector,
        properties,
        new TransactionTemplate(transactionManager),
        Clock.systemUTC());
  }

  DetectionCoordinator(
      LogEventRepository logEventRepository,
      DetectionCheckpointRepository checkpointRepository,
      MetricsAggregationService aggregationService,
      AnomalyDetector anomalyDetector,
      DetectionProperties properties,
      TransactionTemplate transactionTemplate,
      Clock clock) {
    this.logEventRepository = logEventRepository;
    this.checkpointRepository = checkpointRepository;
    this.aggregationService = aggregationService;
    this.anomalyDetector = anomalyDetector;
    this.properties = properties;
    this.transactionTemplate = transactionTemplate;
    this.clock = clock;
  }

  /**
   * Discovers all known services in deterministic order and processes any pending completed minutes
   * for each service independently.
   */
  public void runOnce() {
    OffsetDateTime currentMinute =
        OffsetDateTime.now(clock).withOffsetSameInstant(ZoneOffset.UTC).truncatedTo(ChronoUnit.MINUTES);
    OffsetDateTime lastCompletedMinute = currentMinute.minusMinutes(1);

    Set<String> services = new TreeSet<>();
    checkpointRepository.findAll().forEach(cp -> services.add(cp.getService()));
    services.addAll(logEventRepository.findDistinctServices());

    for (String service : services) {
      try {
        processService(service, lastCompletedMinute);
      } catch (Exception ex) {
        log.error("Failed detection cycle for service {}", service, ex);
      }
    }
  }

  private void processService(String service, OffsetDateTime lastCompletedMinute) {
    Optional<OffsetDateTime> startOpt = resolveStartMinute(service, lastCompletedMinute);
    if (startOpt.isEmpty()) {
      return;
    }

    OffsetDateTime startMinute = startOpt.get();
    if (startMinute.isAfter(lastCompletedMinute)) {
      return;
    }

    for (OffsetDateTime m = startMinute; !m.isAfter(lastCompletedMinute); m = m.plusMinutes(1)) {
      OffsetDateTime minute = m;
      aggregationService.aggregateCompletedMinute(service, minute);
      transactionTemplate.executeWithoutResult(
          status -> {
            anomalyDetector.evaluate(service, minute);
            checkpointRepository.save(new DetectionCheckpoint(service, minute));
          });
    }
  }

  private Optional<OffsetDateTime> resolveStartMinute(
      String service, OffsetDateTime lastCompletedMinute) {
    Optional<DetectionCheckpoint> existing = checkpointRepository.findById(service);
    if (existing.isPresent()) {
      return Optional.of(
          existing.get().getLastProcessedMinute().withOffsetSameInstant(ZoneOffset.UTC).plusMinutes(1));
    }

    Optional<OffsetDateTime> earliestOpt = logEventRepository.findEarliestTimestampByService(service);
    if (earliestOpt.isEmpty()) {
      return Optional.empty();
    }

    OffsetDateTime earliestMinute =
        earliestOpt.get().withOffsetSameInstant(ZoneOffset.UTC).truncatedTo(ChronoUnit.MINUTES);
    OffsetDateTime capStart =
        lastCompletedMinute.minusMinutes(properties.getMaxCatchUpMinutes() - 1L);
    return Optional.of(earliestMinute.isBefore(capStart) ? capStart : earliestMinute);
  }
}
