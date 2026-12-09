package com.traceback.demoshop.logging;

import java.time.OffsetDateTime;

/** Structured log entry matching TraceBack {@code POST /api/v1/logs} schema. */
public record TracebackLogEntry(
    OffsetDateTime timestamp,
    String service,
    String level,
    String message,
    Integer httpStatus,
    Long durationMs,
    String traceId,
    String version) {}
