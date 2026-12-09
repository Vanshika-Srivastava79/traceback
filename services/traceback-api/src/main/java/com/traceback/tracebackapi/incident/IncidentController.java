package com.traceback.tracebackapi.incident;

import com.traceback.tracebackapi.analysis.IncidentInvestigationService;
import com.traceback.tracebackapi.analysis.dto.InvestigationResponse;
import com.traceback.tracebackapi.incident.dto.IncidentResponse;
import com.traceback.tracebackapi.incident.dto.PagedIncidentResponse;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Thin REST controller for querying and investigating incidents at {@code /api/v1/incidents}. */
@RestController
@RequestMapping("/api/v1/incidents")
public class IncidentController {

  private final IncidentService incidentService;
  private final IncidentInvestigationService investigationService;

  public IncidentController(
      IncidentService incidentService, IncidentInvestigationService investigationService) {
    this.incidentService = incidentService;
    this.investigationService = investigationService;
  }

  @GetMapping
  public ResponseEntity<PagedIncidentResponse> list(
      @RequestParam(required = false) String service,
      @RequestParam(required = false) String status,
      @RequestParam(required = false) String severity,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "20") int size) {
    return ResponseEntity.ok(incidentService.listIncidents(service, status, severity, page, size));
  }

  @GetMapping("/{id}")
  public ResponseEntity<IncidentResponse> getById(@PathVariable UUID id) {
    return ResponseEntity.ok(incidentService.getIncident(id));
  }

  @PostMapping("/{id}/investigate")
  public ResponseEntity<InvestigationResponse> investigate(@PathVariable UUID id) {
    return ResponseEntity.ok(investigationService.investigate(id));
  }
}
