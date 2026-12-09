package com.traceback.tracebackapi.incident;

import com.traceback.tracebackapi.incident.Incident.AnomalyKind;
import com.traceback.tracebackapi.incident.Incident.IncidentSeverity;
import com.traceback.tracebackapi.incident.Incident.IncidentStatus;
import com.traceback.tracebackapi.incident.dto.IncidentResponse;
import com.traceback.tracebackapi.incident.dto.PagedIncidentResponse;
import com.traceback.tracebackapi.metrics.MetricsMinute;
import com.traceback.tracebackapi.metrics.MetricsMinute.MetricsMinuteId;
import com.traceback.tracebackapi.metrics.MetricsMinuteRepository;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Business logic for querying and mapping persisted {@link Incident} records. */
@Service
@Transactional(readOnly = true)
public class IncidentService {

  private static final int MAX_PAGE_SIZE = 100;

  private final IncidentRepository incidentRepository;
  private final MetricsMinuteRepository metricsMinuteRepository;

  public IncidentService(
      IncidentRepository incidentRepository, MetricsMinuteRepository metricsMinuteRepository) {
    this.incidentRepository = incidentRepository;
    this.metricsMinuteRepository = metricsMinuteRepository;
  }

  public PagedIncidentResponse listIncidents(
      String service, String status, String severity, int page, int size) {
    if (page < 0) {
      throw new IllegalArgumentException("page must be 0 or greater");
    }
    if (size < 1 || size > MAX_PAGE_SIZE) {
      throw new IllegalArgumentException("size must be between 1 and " + MAX_PAGE_SIZE);
    }

    String normalizedService = (service == null || service.isBlank()) ? null : service.trim();
    IncidentStatus parsedStatus = parseEnum(status, IncidentStatus.class, "status");
    IncidentSeverity parsedSeverity = parseEnum(severity, IncidentSeverity.class, "severity");

    Pageable pageable = PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "openedAt"));
    Page<Incident> result =
        incidentRepository.findFiltered(normalizedService, parsedStatus, parsedSeverity, pageable);

    List<IncidentResponse> items = result.getContent().stream().map(this::toResponse).toList();
    return new PagedIncidentResponse(
        items, result.getNumber(), result.getSize(), result.getTotalElements(), result.getTotalPages());
  }

  public IncidentResponse getIncident(UUID id) {
    Incident incident =
        incidentRepository.findById(id).orElseThrow(() -> new IncidentNotFoundException(id));
    return toResponse(incident);
  }

  private IncidentResponse toResponse(Incident incident) {
    Double observedValue = resolveObservedValue(incident);
    return IncidentResponse.from(incident, observedValue);
  }

  private Double resolveObservedValue(Incident incident) {
    return metricsMinuteRepository
        .findById(new MetricsMinuteId(incident.getService(), incident.getOpenedAt()))
        .map(metric -> extractMetricValue(incident.getKind(), metric))
        .orElse(null);
  }

  private Double extractMetricValue(AnomalyKind kind, MetricsMinute metric) {
    return switch (kind) {
      case ERROR_RATE ->
          metric.getTotal() > 0 ? (double) metric.getFailed() / metric.getTotal() : null;
      case LATENCY_P95 -> metric.getP95Ms();
    };
  }

  private <E extends Enum<E>> E parseEnum(String raw, Class<E> enumType, String fieldName) {
    if (raw == null || raw.isBlank()) {
      return null;
    }
    try {
      return Enum.valueOf(enumType, raw.trim().toUpperCase(Locale.ROOT));
    } catch (IllegalArgumentException ex) {
      throw new IllegalArgumentException("Invalid " + fieldName + " value");
    }
  }

  /** Thrown when an incident cannot be found by ID. */
  public static class IncidentNotFoundException extends RuntimeException {
    public IncidentNotFoundException(UUID id) {
      super("Incident not found");
    }
  }
}
