package com.traceback.tracebackapi.incident.dto;

import java.util.List;

/** Paginated API response wrapper for incident listings. */
public record PagedIncidentResponse(
    List<IncidentResponse> items, int page, int size, long totalElements, int totalPages) {}
