package com.traceback.tracebackapi.detect;

import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * Pure Java calculator for historical baseline mean and population standard deviation.
 *
 * <p>Contract: callers must supply only historical completed-minute samples (never the current
 * in-progress minute or the evaluation window itself). Missing minutes must simply be omitted,
 * never padded with zero.
 */
@Component
public class BaselineCalculator {

  private final DetectionProperties properties;

  public BaselineCalculator(DetectionProperties properties) {
    this.properties = properties;
  }

  /**
   * Computes arithmetic mean and population standard deviation over valid historical samples.
   *
   * @return {@link Optional#empty()} if fewer than {@code minHistoryMinutes} valid samples remain
   *     after excluding low-traffic, null, and non-finite entries.
   */
  public Optional<BaselineStats> calculate(List<MetricSample> historicalSamples) {
    if (historicalSamples == null || historicalSamples.isEmpty()) {
      return Optional.empty();
    }

    int minEvents = properties.getMinEventsPerMinute();
    int minHistory = properties.getMinHistoryMinutes();

    double[] validValues =
        historicalSamples.stream()
            .filter(s -> s != null && s.eventCount() >= minEvents)
            .filter(s -> s.value() != null && Double.isFinite(s.value()))
            .mapToDouble(MetricSample::value)
            .toArray();

    if (validValues.length < minHistory) {
      return Optional.empty();
    }

    double sum = 0.0;
    for (double v : validValues) {
      sum += v;
    }
    double mean = sum / validValues.length;

    double squaredDiffSum = 0.0;
    for (double v : validValues) {
      double diff = v - mean;
      squaredDiffSum += diff * diff;
    }
    double stdDev = Math.sqrt(squaredDiffSum / validValues.length);

    return Optional.of(new BaselineStats(mean, stdDev, validValues.length));
  }

  /** Single historical completed-minute metric observation. */
  public record MetricSample(long eventCount, Double value) {}

  /** Computed baseline statistics and number of valid historical minutes used. */
  public record BaselineStats(double mean, double stdDev, int sampleCount) {}
}
