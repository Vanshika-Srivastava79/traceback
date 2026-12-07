package com.traceback.tracebackapi.ingest.dto;

import com.traceback.tracebackapi.ingest.LogLevel;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.OffsetDateTime;

/** Request DTO for a single log event in an ingest batch. */
public record LogEntryRequest(
    @NotNull(message = "timestamp is required") OffsetDateTime timestamp,
    @NotBlank(message = "service is required")
        @Size(max = 100, message = "service must be 100 characters or fewer")
        String service,
    @NotNull(message = "level is required") LogLevel level,
    @NotBlank(message = "message is required")
        @Size(max = 8192, message = "message must be 8192 characters or fewer")
        String message,
    @Min(value = 100, message = "httpStatus must be between 100 and 599")
        @Max(value = 599, message = "httpStatus must be between 100 and 599")
        Integer httpStatus,
    @Min(value = 0, message = "durationMs must be non-negative") Long durationMs,
    @Size(max = 128, message = "traceId must be 128 characters or fewer") String traceId,
    @Size(max = 64, message = "version must be 64 characters or fewer") String version) {}
