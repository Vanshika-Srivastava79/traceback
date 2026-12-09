package com.traceback.demoshop.logging;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.concurrent.atomic.AtomicInteger;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Thread-safe bounded buffer that collects structured application logs and flushes them in batches
 * to {@link TracebackLogClient}. Request threads never block on external HTTP calls.
 */
@Component
public class TracebackLogBuffer {

  private static final Logger log = LoggerFactory.getLogger(TracebackLogBuffer.class);
  private static final int MAX_BUFFER_SIZE = 1000;
  private static final int MAX_TRACEBACK_BATCH = 500;

  private final TracebackLogClient logClient;
  private final String serviceName;
  private final String version;
  private final int batchSize;
  private final boolean flushEnabled;
  private final ConcurrentLinkedDeque<TracebackLogEntry> queue = new ConcurrentLinkedDeque<>();
  private final AtomicInteger approxSize = new AtomicInteger(0);

  public TracebackLogBuffer(
      TracebackLogClient logClient,
      @Value("${traceback.ingest.service-name:demo-shop}") String serviceName,
      @Value("${traceback.ingest.version:1.0.0}") String version,
      @Value("${traceback.ingest.batch-size:20}") int batchSize,
      @Value("${traceback.ingest.flush-enabled:true}") boolean flushEnabled) {
    this.logClient = logClient;
    this.serviceName = serviceName;
    this.version = version;
    this.batchSize = Math.max(1, Math.min(batchSize, MAX_TRACEBACK_BATCH));
    this.flushEnabled = flushEnabled;
  }

  public void record(
      String level, String message, Integer httpStatus, Long durationMs, String traceId) {
    TracebackLogEntry entry =
        new TracebackLogEntry(
            OffsetDateTime.now(ZoneOffset.UTC),
            serviceName,
            level,
            message,
            httpStatus,
            durationMs,
            traceId,
            version);

    logLocally(entry);
    enqueue(entry);
  }

  @Scheduled(fixedDelayString = "${traceback.ingest.flush-interval-ms:2000}")
  public void scheduledFlush() {
    if (flushEnabled) {
      flush();
    }
  }

  /** Drains up to {@code batchSize} buffered entries and sends them to TraceBack. */
  public int flush() {
    List<TracebackLogEntry> batch = new ArrayList<>(batchSize);
    for (int i = 0; i < batchSize; i++) {
      TracebackLogEntry entry = queue.pollFirst();
      if (entry == null) {
        break;
      }
      approxSize.decrementAndGet();
      batch.add(entry);
    }
    if (batch.isEmpty()) {
      return 0;
    }
    logClient.sendBatch(batch);
    return batch.size();
  }

  public int bufferedCount() {
    return queue.size();
  }

  private void enqueue(TracebackLogEntry entry) {
    if (approxSize.get() >= MAX_BUFFER_SIZE) {
      if (queue.pollFirst() != null) {
        approxSize.decrementAndGet();
      }
    }
    queue.addLast(entry);
    approxSize.incrementAndGet();
  }

  private void logLocally(TracebackLogEntry entry) {
    switch (entry.level()) {
      case "ERROR", "FATAL" ->
          log.error(
              "traceId={} status={} durationMs={} {}",
              entry.traceId(),
              entry.httpStatus(),
              entry.durationMs(),
              entry.message());
      case "WARN" ->
          log.warn(
              "traceId={} status={} durationMs={} {}",
              entry.traceId(),
              entry.httpStatus(),
              entry.durationMs(),
              entry.message());
      default ->
          log.info(
              "traceId={} status={} durationMs={} {}",
              entry.traceId(),
              entry.httpStatus(),
              entry.durationMs(),
              entry.message());
    }
  }
}
