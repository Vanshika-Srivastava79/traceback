package com.traceback.tracebackapi.incident;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Repository for persisting and querying {@link Incident} records. */
public interface IncidentRepository extends JpaRepository<Incident, UUID> {

  Optional<Incident> findByServiceAndKindAndStatus(
      String service, Incident.AnomalyKind kind, Incident.IncidentStatus status);

  List<Incident> findByServiceOrderByOpenedAtDesc(String service);

  @Query(
      """
      SELECT i FROM Incident i
      WHERE (:service IS NULL OR i.service = :service)
        AND (:status IS NULL OR i.status = :status)
        AND (:severity IS NULL OR i.severity = :severity)
      """)
  Page<Incident> findFiltered(
      @Param("service") String service,
      @Param("status") Incident.IncidentStatus status,
      @Param("severity") Incident.IncidentSeverity severity,
      Pageable pageable);
}
