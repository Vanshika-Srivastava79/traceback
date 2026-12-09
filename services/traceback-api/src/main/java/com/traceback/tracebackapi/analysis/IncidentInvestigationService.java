package com.traceback.tracebackapi.analysis;

import com.traceback.tracebackapi.analysis.AiServiceClient.AiInvestigationResult;
import com.traceback.tracebackapi.analysis.dto.InvestigationResponse;
import com.traceback.tracebackapi.analysis.dto.InvestigationResponse.EvidenceRef;
import com.traceback.tracebackapi.incident.IncidentRepository;
import com.traceback.tracebackapi.incident.IncidentService.IncidentNotFoundException;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

/**
 * Coordinates cached, concurrency-safe incident investigations without holding DB transactions
 * open during external HTTP calls to the Python AI service.
 */
@Service
public class IncidentInvestigationService {

  private static final int MAX_CAUSE_LENGTH = 400;
  private static final TypeReference<List<EvidenceRef>> EVIDENCE_LIST_TYPE =
      new TypeReference<>() {};

  private final IncidentRepository incidentRepository;
  private final IncidentAnalysisRepository analysisRepository;
  private final AiServiceClient aiServiceClient;
  private final ObjectMapper objectMapper;
  private final TransactionTemplate transactionTemplate;
  private final ConcurrentHashMap<UUID, Object> incidentLocks = new ConcurrentHashMap<>();

  public IncidentInvestigationService(
      IncidentRepository incidentRepository,
      IncidentAnalysisRepository analysisRepository,
      AiServiceClient aiServiceClient,
      ObjectMapper objectMapper,
      PlatformTransactionManager transactionManager) {
    this.incidentRepository = incidentRepository;
    this.analysisRepository = analysisRepository;
    this.aiServiceClient = aiServiceClient;
    this.objectMapper = objectMapper;
    this.transactionTemplate = new TransactionTemplate(transactionManager);
  }

  /** Returns a cached investigation or runs a single-shot AI investigation and persists it. */
  public InvestigationResponse investigate(UUID incidentId) {
    if (!incidentRepository.existsById(incidentId)) {
      throw new IncidentNotFoundException(incidentId);
    }

    Optional<IncidentAnalysis> cached = analysisRepository.findByIncidentId(incidentId);
    if (cached.isPresent()) {
      return toResponse(cached.get(), true);
    }

    Object lock = incidentLocks.computeIfAbsent(incidentId, id -> new Object());
    try {
      synchronized (lock) {
        Optional<IncidentAnalysis> existing = analysisRepository.findByIncidentId(incidentId);
        if (existing.isPresent()) {
          return toResponse(existing.get(), true);
        }

        // External HTTP call happens strictly outside any database transaction.
        AiInvestigationResult result = aiServiceClient.investigate(incidentId);
        String evidenceJson = objectMapper.writeValueAsString(result.evidence());
        String boundedCause =
            result.cause().length() > MAX_CAUSE_LENGTH
                ? result.cause().substring(0, MAX_CAUSE_LENGTH)
                : result.cause();

        IncidentAnalysis toSave =
            new IncidentAnalysis(
                UUID.randomUUID(),
                incidentId,
                OffsetDateTime.now(ZoneOffset.UTC),
                boundedCause,
                result.explanation(),
                evidenceJson,
                result.fix(),
                result.confidence(),
                result.unsure(),
                result.model());

        try {
          IncidentAnalysis saved =
              transactionTemplate.execute(status -> analysisRepository.save(toSave));
          return toResponse(saved, false);
        } catch (DataIntegrityViolationException ex) {
          return analysisRepository
              .findByIncidentId(incidentId)
              .map(found -> toResponse(found, true))
              .orElseThrow(() -> ex);
        }
      }
    } finally {
      incidentLocks.remove(incidentId, lock);
    }
  }

  private InvestigationResponse toResponse(IncidentAnalysis analysis, boolean cached) {
    List<EvidenceRef> evidence =
        objectMapper.readValue(analysis.getEvidenceJson(), EVIDENCE_LIST_TYPE);
    return InvestigationResponse.from(analysis, evidence, cached);
  }
}
