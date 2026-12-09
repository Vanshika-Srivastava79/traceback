package com.traceback.tracebackapi.incident;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/** Repository for persisting and querying {@link Incident} records. */
public interface IncidentRepository extends JpaRepository<Incident, UUID> {

  Optional<Incident> findByServiceAndKindAndStatus(
      String service, Incident.AnomalyKind kind, Incident.IncidentStatus status);

  List<Incident> findByServiceOrderByOpenedAtDesc(String service);
}
