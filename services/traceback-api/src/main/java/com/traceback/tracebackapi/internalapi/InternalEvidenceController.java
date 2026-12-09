package com.traceback.tracebackapi.internalapi;

import com.traceback.tracebackapi.evidence.EvidenceBuilderService;
import com.traceback.tracebackapi.evidence.EvidencePacketResponse;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Read-only internal API exposing incident evidence packets to the AI service. */
@RestController
@RequestMapping("/internal/v1/incidents")
public class InternalEvidenceController {

  private final EvidenceBuilderService evidenceBuilderService;

  public InternalEvidenceController(EvidenceBuilderService evidenceBuilderService) {
    this.evidenceBuilderService = evidenceBuilderService;
  }

  @GetMapping("/{id}/evidence")
  public ResponseEntity<EvidencePacketResponse> getEvidence(@PathVariable UUID id) {
    return ResponseEntity.ok(evidenceBuilderService.buildEvidence(id));
  }
}
