package com.traceback.tracebackapi.detect;

import jakarta.validation.constraints.Min;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;
import org.springframework.validation.annotation.Validated;

/**
 * Configurable thresholds for baseline calculation and anomaly detection ({@code docs/design.md} §7).
 */
@Component
@Validated
@ConfigurationProperties(prefix = "traceback.detect")
public class DetectionProperties {

  /** Number of preceding minutes used to compute the historical baseline. */
  @Min(1)
  private int baselineWindowMinutes = 60;

  /** Minimum valid historical minutes required before detection is allowed. */
  @Min(1)
  private int minHistoryMinutes = 30;

  /** Minimum log events required in a minute for that minute to be statistically valid. */
  @Min(1)
  private int minEventsPerMinute = 20;

  /** Maximum number of historical minutes to catch up on first run when no checkpoint exists. */
  @Min(1)
  private int maxCatchUpMinutes = 1440;

  public int getBaselineWindowMinutes() {
    return baselineWindowMinutes;
  }

  public void setBaselineWindowMinutes(int baselineWindowMinutes) {
    this.baselineWindowMinutes = baselineWindowMinutes;
  }

  public int getMinHistoryMinutes() {
    return minHistoryMinutes;
  }

  public void setMinHistoryMinutes(int minHistoryMinutes) {
    this.minHistoryMinutes = minHistoryMinutes;
  }

  public int getMinEventsPerMinute() {
    return minEventsPerMinute;
  }

  public void setMinEventsPerMinute(int minEventsPerMinute) {
    this.minEventsPerMinute = minEventsPerMinute;
  }

  public int getMaxCatchUpMinutes() {
    return maxCatchUpMinutes;
  }

  public void setMaxCatchUpMinutes(int maxCatchUpMinutes) {
    this.maxCatchUpMinutes = maxCatchUpMinutes;
  }
}
