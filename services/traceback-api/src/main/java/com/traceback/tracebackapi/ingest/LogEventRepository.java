package com.traceback.tracebackapi.ingest;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Repository for persisting and querying {@link LogEvent} records. */
public interface LogEventRepository extends JpaRepository<LogEvent, UUID> {

  @Query("SELECT DISTINCT e.service FROM LogEvent e ORDER BY e.service ASC")
  List<String> findDistinctServices();

  @Query("SELECT MIN(e.ts) FROM LogEvent e WHERE e.service = :service")
  Optional<OffsetDateTime> findEarliestTimestampByService(@Param("service") String service);

  List<LogEvent> findByServiceAndTsGreaterThanEqualAndTsLessThanOrderByTsDesc(
      String service, OffsetDateTime fromInclusive, OffsetDateTime toExclusive, Pageable pageable);
}
