package com.traceback.tracebackapi.ingest.dto;

/** Response DTO returned after accepting a log batch. */
public record LogBatchResponse(int accepted) {}
