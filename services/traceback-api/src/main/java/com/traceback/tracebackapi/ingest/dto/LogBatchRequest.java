package com.traceback.tracebackapi.ingest.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import java.util.List;

/** Request DTO wrapping a batch of log events for {@code POST /api/v1/logs}. */
public record LogBatchRequest(
    @NotEmpty(message = "logs must contain at least one event")
        @Size(max = 500, message = "logs batch must contain 500 events or fewer")
        List<@Valid LogEntryRequest> logs) {}
