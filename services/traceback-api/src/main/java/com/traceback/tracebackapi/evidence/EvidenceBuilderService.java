package com.traceback.tracebackapi.evidence;

import com.traceback.tracebackapi.evidence.EvidencePacketResponse.LogPatternEvidence;
import com.traceback.tracebackapi.evidence.EvidencePacketResponse.MetricEvidence;
import com.traceback.tracebackapi.incident.Incident;
import com.traceback.tracebackapi.incident.Incident.AnomalyKind;
import com.traceback.tracebackapi.incident.IncidentRepository;
import com.traceback.tracebackapi.incident.IncidentService.IncidentNotFoundException;
import com.traceback.tracebackapi.ingest.LogEvent;
import com.traceback.tracebackapi.ingest.LogEventRepository;
import com.traceback.tracebackapi.metrics.MetricsMinute;
import com.traceback.tracebackapi.metrics.MetricsMinute.MetricsMinuteId;
import com.traceback.tracebackapi.metrics.MetricsMinuteRepository;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Builds bounded, redacted evidence packets for incidents without modifying stored logs.
 *
 * <p>The evidence window intentionally focuses on incident onset ({@code [openedAt - 15m,
 * min(closedAt + 1m, openedAt + maxWindowAfterMinutes))}) rather than the entire lifetime of a
 * long-running incident, and is additionally capped at {@code maxMetricsRows}.
 */
@Service
@Transactional(readOnly = true)
public class EvidenceBuilderService {

  private static final int MAX_LOGS_SCANNED = 500;
  private static final int WINDOW_BEFORE_MINUTES = 15;
  private static final int OPEN_WINDOW_AFTER_MINUTES = 5;

  private static final Pattern BEARER_PATTERN =
      Pattern.compile("(?i)Bearer\\s+[A-Za-z0-9\\-._~+/]+=*");
  private static final Pattern BASIC_AUTH_PATTERN =
      Pattern.compile("(?i)Basic\\s+[A-Za-z0-9+/]+=*");
  private static final Pattern URL_CREDENTIALS_PATTERN =
      Pattern.compile("(https?://)([^/\\s:@]+):([^/\\s@]+)@");
  private static final Pattern JWT_PATTERN =
      Pattern.compile("\\beyJ[A-Za-z0-9_-]+\\.[A-Za-z0-9_-]+\\.[A-Za-z0-9_-]+\\b");
  private static final Pattern PROVIDER_KEY_PATTERN =
      Pattern.compile(
          "\\b(AIza[0-9A-Za-z_-]{20,}|sk-[0-9A-Za-z_-]{20,}|ghp_[0-9A-Za-z]{20,}|AKIA[0-9A-Z]{16})\\b");
  private static final Pattern QUOTED_SECRET_KV_PATTERN =
      Pattern.compile(
          "(?i)\\b(password|passwd|pwd|secret|api[_-]?key|token|auth(?:orization)?)\\s*([:=])\\s*(?:\"[^\"]*\"|'[^']*')");
  private static final Pattern SECRET_KV_PATTERN =
      Pattern.compile(
          "(?i)\\b(password|passwd|pwd|secret|api[_-]?key|token|auth(?:orization)?)\\s*([:=])\\s*[^\\s,;]+");
  private static final Pattern EMAIL_PATTERN =
      Pattern.compile("\\b[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}\\b");
  private static final Pattern CARD_PATTERN =
      Pattern.compile("\\b(?:\\d[ -]*?){13,19}\\b");

  private final IncidentRepository incidentRepository;
  private final MetricsMinuteRepository metricsMinuteRepository;
  private final LogEventRepository logEventRepository;
  private final int maxPatterns;
  private final int maxSamplesPerPattern;
  private final int maxMessageLength;
  private final int maxWindowAfterMinutes;
  private final int maxMetricsRows;

  public EvidenceBuilderService(
      IncidentRepository incidentRepository,
      MetricsMinuteRepository metricsMinuteRepository,
      LogEventRepository logEventRepository,
      @Value("${traceback.evidence.max-patterns:10}") int maxPatterns,
      @Value("${traceback.evidence.max-samples-per-pattern:3}") int maxSamplesPerPattern,
      @Value("${traceback.evidence.max-message-length:500}") int maxMessageLength,
      @Value("${traceback.evidence.max-window-after-minutes:45}") int maxWindowAfterMinutes,
      @Value("${traceback.evidence.max-metrics-rows:60}") int maxMetricsRows) {
    this.incidentRepository = incidentRepository;
    this.metricsMinuteRepository = metricsMinuteRepository;
    this.logEventRepository = logEventRepository;
    this.maxPatterns = maxPatterns;
    this.maxSamplesPerPattern = maxSamplesPerPattern;
    this.maxMessageLength = maxMessageLength;
    this.maxWindowAfterMinutes = maxWindowAfterMinutes;
    this.maxMetricsRows = maxMetricsRows;
  }

  public EvidencePacketResponse buildEvidence(UUID incidentId) {
    Incident incident =
        incidentRepository
            .findById(incidentId)
            .orElseThrow(() -> new IncidentNotFoundException(incidentId));

    OffsetDateTime windowStart = incident.getOpenedAt().minusMinutes(WINDOW_BEFORE_MINUTES);
    OffsetDateTime windowEnd = resolveWindowEnd(incident);

    Double observedValue = resolveObservedValue(incident);

    List<MetricEvidence> metrics =
        metricsMinuteRepository
            .findByServiceAndMinuteTsGreaterThanEqualAndMinuteTsLessThanOrderByMinuteTsAsc(
                incident.getService(), windowStart, windowEnd)
            .stream()
            .limit(maxMetricsRows)
            .map(
                m ->
                    new MetricEvidence(
                        "metric:" + m.getMinuteTs().toInstant(),
                        m.getMinuteTs(),
                        m.getTotal(),
                        m.getFailed(),
                        m.getCount4xx(),
                        m.getCount5xx(),
                        m.getP50Ms(),
                        m.getP95Ms()))
            .toList();

    List<LogEvent> logs =
        logEventRepository.findByServiceAndTsGreaterThanEqualAndTsLessThanOrderByTsDesc(
            incident.getService(), windowStart, windowEnd, PageRequest.of(0, MAX_LOGS_SCANNED));

    List<LogPatternEvidence> patterns = groupAndRedact(logs);

    return new EvidencePacketResponse(
        incident.getId(),
        incident.getService(),
        incident.getKind(),
        incident.getStatus(),
        incident.getSeverity(),
        incident.getOpenedAt(),
        incident.getClosedAt(),
        incident.getBaselineMean(),
        incident.getBaselineStd(),
        observedValue,
        windowStart,
        windowEnd,
        metrics,
        patterns);
  }

  private List<LogPatternEvidence> groupAndRedact(List<LogEvent> logs) {
    Map<String, PatternGroup> groups = new LinkedHashMap<>();
    for (LogEvent log : logs) {
      String hash = log.getTemplateHash() != null ? log.getTemplateHash() : "unfingerprinted";
      PatternGroup group = groups.computeIfAbsent(hash, h -> new PatternGroup(h, log.getLevel()));
      group.count++;
      if (group.samples.size() < maxSamplesPerPattern) {
        group.samples.add(redactAndBound(log.getMessage()));
      }
    }

    return groups.values().stream()
        .sorted(Comparator.comparingLong((PatternGroup g) -> g.count).reversed())
        .limit(maxPatterns)
        .map(
            g ->
                new LogPatternEvidence(
                    "pattern:" + g.templateHash, g.templateHash, g.count, g.level, g.samples))
        .toList();
  }

  private OffsetDateTime resolveWindowEnd(Incident incident) {
    if (incident.getClosedAt() == null) {
      return incident.getOpenedAt().plusMinutes(OPEN_WINDOW_AFTER_MINUTES);
    }
    OffsetDateTime closedEnd = incident.getClosedAt().plusMinutes(1);
    OffsetDateTime maxEnd = incident.getOpenedAt().plusMinutes(maxWindowAfterMinutes);
    return closedEnd.isBefore(maxEnd) ? closedEnd : maxEnd;
  }

  String redactAndBound(String message) {
    if (message == null) {
      return "";
    }
    String clean = BEARER_PATTERN.matcher(message).replaceAll("Bearer [REDACTED]");
    clean = BASIC_AUTH_PATTERN.matcher(clean).replaceAll("Basic [REDACTED]");
    clean = URL_CREDENTIALS_PATTERN.matcher(clean).replaceAll("$1[REDACTED_USER]:[REDACTED_PASS]@");
    clean = JWT_PATTERN.matcher(clean).replaceAll("[REDACTED_JWT]");
    clean = PROVIDER_KEY_PATTERN.matcher(clean).replaceAll("[REDACTED_KEY]");
    clean = QUOTED_SECRET_KV_PATTERN.matcher(clean).replaceAll("$1$2[REDACTED]");
    clean = SECRET_KV_PATTERN.matcher(clean).replaceAll("$1$2[REDACTED]");
    clean = EMAIL_PATTERN.matcher(clean).replaceAll("[REDACTED_EMAIL]");
    clean = CARD_PATTERN.matcher(clean).replaceAll("[REDACTED_CARD]");
    if (clean.length() > maxMessageLength) {
      return clean.substring(0, maxMessageLength) + "...";
    }
    return clean;
  }

  private Double resolveObservedValue(Incident incident) {
    return metricsMinuteRepository
        .findById(new MetricsMinuteId(incident.getService(), incident.getOpenedAt()))
        .map(m -> extractMetricValue(incident.getKind(), m))
        .orElse(null);
  }

  private Double extractMetricValue(AnomalyKind kind, MetricsMinute metric) {
    return switch (kind) {
      case ERROR_RATE ->
          metric.getTotal() > 0 ? (double) metric.getFailed() / metric.getTotal() : null;
      case LATENCY_P95 -> metric.getP95Ms();
    };
  }

  private static final class PatternGroup {
    private final String templateHash;
    private final String level;
    private long count;
    private final List<String> samples = new ArrayList<>();

    private PatternGroup(String templateHash, String level) {
      this.templateHash = templateHash;
      this.level = level;
    }
  }
}
