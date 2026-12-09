package com.traceback.tracebackapi.analysis;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/** Repository for persisting and retrieving {@link IncidentAnalysis} records. */
public interface IncidentAnalysisRepository extends JpaRepository<IncidentAnalysis, UUID> {

  Optional<IncidentAnalysis> findByIncidentId(UUID incidentId);
}
