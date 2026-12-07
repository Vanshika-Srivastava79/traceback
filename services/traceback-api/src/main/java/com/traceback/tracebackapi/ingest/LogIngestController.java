package com.traceback.tracebackapi.ingest;

import com.traceback.tracebackapi.ingest.dto.LogBatchRequest;
import com.traceback.tracebackapi.ingest.dto.LogBatchResponse;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Thin REST controller for log ingestion at {@code /api/v1/logs}. */
@RestController
@RequestMapping("/api/v1/logs")
public class LogIngestController {

  private final LogIngestService logIngestService;

  public LogIngestController(LogIngestService logIngestService) {
    this.logIngestService = logIngestService;
  }

  @PostMapping
  public ResponseEntity<LogBatchResponse> ingest(@Valid @RequestBody LogBatchRequest request) {
    int accepted = logIngestService.ingestBatch(request);
    return ResponseEntity.accepted().body(new LogBatchResponse(accepted));
  }
}
