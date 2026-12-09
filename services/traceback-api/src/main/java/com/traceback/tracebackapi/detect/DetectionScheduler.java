package com.traceback.tracebackapi.detect;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

/** Triggers periodic metrics aggregation and anomaly detection on a fixed delay. */
@Configuration
@EnableScheduling
@ConditionalOnProperty(
    name = "traceback.detect.scheduling-enabled",
    havingValue = "true",
    matchIfMissing = true)
public class DetectionScheduler {

  private static final Logger log = LoggerFactory.getLogger(DetectionScheduler.class);

  private final DetectionCoordinator detectionCoordinator;

  public DetectionScheduler(DetectionCoordinator detectionCoordinator) {
    this.detectionCoordinator = detectionCoordinator;
  }

  @Scheduled(fixedDelayString = "${traceback.detect.schedule-interval-ms:60000}")
  public void runScheduledCycle() {
    try {
      detectionCoordinator.runOnce();
    } catch (Exception ex) {
      log.error("Unexpected failure during scheduled detection cycle", ex);
    }
  }
}
