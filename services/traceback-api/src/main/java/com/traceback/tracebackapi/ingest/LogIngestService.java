package com.traceback.tracebackapi.ingest;

import com.traceback.tracebackapi.ingest.dto.LogBatchRequest;
import com.traceback.tracebackapi.ingest.dto.LogEntryRequest;
import com.traceback.tracebackapi.parse.LogTemplateBuilder;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Validates timestamp windows, maps incoming log batches, and persists them. */
@Service
public class LogIngestService {

  private static final long MAX_AGE_HOURS = 24;
  private static final long MAX_FUTURE_MINUTES = 5;

  private final LogEventRepository logEventRepository;
  private final LogTemplateBuilder logTemplateBuilder;

  public LogIngestService(
      LogEventRepository logEventRepository, LogTemplateBuilder logTemplateBuilder) {
    this.logEventRepository = logEventRepository;
    this.logTemplateBuilder = logTemplateBuilder;
  }

  /** Validates and persists all events in the batch, returning the accepted count. */
  @Transactional
  public int ingestBatch(LogBatchRequest request) {
    OffsetDateTime receivedAt = OffsetDateTime.now(ZoneOffset.UTC);
    Instant now = receivedAt.toInstant();
    Instant oldestAllowed = now.minus(MAX_AGE_HOURS, ChronoUnit.HOURS);
    Instant newestAllowed = now.plus(MAX_FUTURE_MINUTES, ChronoUnit.MINUTES);

    List<LogEvent> events =
        request.logs().stream()
            .map(entry -> toEntity(entry, receivedAt, oldestAllowed, newestAllowed))
            .toList();

    logEventRepository.saveAll(events);
    return events.size();
  }

  private LogEvent toEntity(
      LogEntryRequest entry,
      OffsetDateTime receivedAt,
      Instant oldestAllowed,
      Instant newestAllowed) {
    OffsetDateTime utcTs = entry.timestamp().withOffsetSameInstant(ZoneOffset.UTC);
    Instant instant = utcTs.toInstant();
    if (instant.isBefore(oldestAllowed)) {
      throw new IllegalArgumentException("timestamp must not be older than 24 hours");
    }
    if (instant.isAfter(newestAllowed)) {
      throw new IllegalArgumentException(
          "timestamp must not be more than 5 minutes in the future");
    }
    String templateHash = logTemplateBuilder.fingerprint(entry.service(), entry.message());
    return new LogEvent(
        UUID.randomUUID(),
        receivedAt,
        utcTs,
        entry.service(),
        entry.level().name(),
        entry.message(),
        templateHash,
        entry.httpStatus(),
        entry.durationMs(),
        entry.traceId(),
        entry.version());
  }
}
