package com.traceback.tracebackapi.detect;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.traceback.tracebackapi.detect.BaselineCalculator.BaselineStats;
import com.traceback.tracebackapi.detect.BaselineCalculator.MetricSample;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class BaselineCalculatorTest {

  private BaselineCalculator calculatorWithMinHistory(int minHistory, int minEvents) {
    DetectionProperties props = new DetectionProperties();
    props.setMinHistoryMinutes(minHistory);
    props.setMinEventsPerMinute(minEvents);
    return new BaselineCalculator(props);
  }

  @Test
  void calculatesMeanAndPopulationStdDevForKnownValues() {
    BaselineCalculator calculator = calculatorWithMinHistory(8, 20);
    List<MetricSample> samples =
        List.of(2.0, 4.0, 4.0, 4.0, 5.0, 5.0, 7.0, 9.0).stream()
            .map(v -> new MetricSample(25, v))
            .toList();

    Optional<BaselineStats> result = calculator.calculate(samples);

    assertThat(result).isPresent();
    assertThat(result.get().mean()).isCloseTo(5.0, within(0.0001));
    assertThat(result.get().stdDev()).isCloseTo(2.0, within(0.0001));
    assertThat(result.get().sampleCount()).isEqualTo(8);
  }

  @Test
  void returnsZeroStdDevWhenAllValuesAreEqual() {
    BaselineCalculator calculator = calculatorWithMinHistory(3, 20);
    List<MetricSample> samples =
        List.of(
            new MetricSample(20, 0.02),
            new MetricSample(30, 0.02),
            new MetricSample(40, 0.02));

    Optional<BaselineStats> result = calculator.calculate(samples);

    assertThat(result).isPresent();
    assertThat(result.get().mean()).isCloseTo(0.02, within(0.0001));
    assertThat(result.get().stdDev()).isCloseTo(0.0, within(0.0001));
    assertThat(result.get().sampleCount()).isEqualTo(3);
  }

  @Test
  void returnsEmptyForNullOrEmptySamples() {
    BaselineCalculator calculator = calculatorWithMinHistory(30, 20);

    assertThat(calculator.calculate(null)).isEmpty();
    assertThat(calculator.calculate(List.of())).isEmpty();
  }

  @Test
  void returnsEmptyWhenValidHistoryIsInsufficient() {
    BaselineCalculator calculator = calculatorWithMinHistory(30, 20);
    List<MetricSample> samples =
        java.util.stream.IntStream.range(0, 29)
            .mapToObj(i -> new MetricSample(25, 0.01))
            .toList();

    assertThat(calculator.calculate(samples)).isEmpty();
  }

  @Test
  void excludesLowEventAndNonFiniteSamplesAndCountsValidOnesOnly() {
    BaselineCalculator calculator = calculatorWithMinHistory(3, 20);
    List<MetricSample> samples =
        java.util.Arrays.asList(
            null,
            new MetricSample(19, 0.99), // low traffic -> excluded
            new MetricSample(25, null), // null value -> excluded
            new MetricSample(25, Double.NaN), // non-finite -> excluded
            new MetricSample(25, Double.POSITIVE_INFINITY), // non-finite -> excluded
            new MetricSample(20, 0.01),
            new MetricSample(30, 0.03),
            new MetricSample(40, 0.05));

    Optional<BaselineStats> result = calculator.calculate(samples);

    assertThat(result).isPresent();
    assertThat(result.get().sampleCount()).isEqualTo(3);
    assertThat(result.get().mean()).isCloseTo(0.03, within(0.0001));
    assertThat(result.get().stdDev()).isCloseTo(Math.sqrt((0.0004 + 0 + 0.0004) / 3.0), within(0.0001));
  }
}
