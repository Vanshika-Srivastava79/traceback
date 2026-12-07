package com.traceback.tracebackapi.ingest;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/** Repository for persisting and querying {@link LogEvent} records. */
public interface LogEventRepository extends JpaRepository<LogEvent, UUID> {}
