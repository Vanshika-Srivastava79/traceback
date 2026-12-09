package com.traceback.demoshop.logging;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

/**
 * Non-blocking HTTP client that ships structured log batches to TraceBack {@code POST /api/v1/logs}.
 * Delivery failures are logged locally without secrets and never interrupt shopping requests.
 */
@Component
public class TracebackLogClient {

  private static final Logger log = LoggerFactory.getLogger(TracebackLogClient.class);
  private static final String API_KEY_HEADER = "X-API-Key";

  private final RestClient restClient;
  private final String ingestUrl;
  private final String apiKey;

  @Autowired
  public TracebackLogClient(
      @Value("${traceback.ingest.url:http://localhost:8080/api/v1/logs}") String ingestUrl,
      @Value("${traceback.ingest.api-key:}") String apiKey,
      @Value("${traceback.ingest.connect-timeout-ms:2000}") long connectTimeoutMs,
      @Value("${traceback.ingest.read-timeout-ms:3000}") long readTimeoutMs) {
    HttpClient httpClient =
        HttpClient.newBuilder().connectTimeout(Duration.ofMillis(connectTimeoutMs)).build();
    JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
    requestFactory.setReadTimeout(Duration.ofMillis(readTimeoutMs));
    this.restClient = RestClient.builder().requestFactory(requestFactory).build();
    this.ingestUrl = ingestUrl;
    this.apiKey = apiKey;
  }

  TracebackLogClient(RestClient restClient, String ingestUrl, String apiKey) {
    this.restClient = restClient;
    this.ingestUrl = ingestUrl;
    this.apiKey = apiKey;
  }

  /**
   * Sends a batch of logs to TraceBack. Returns {@code true} if accepted, {@code false} if skipped
   * or delivery failed. Never throws or logs the API key.
   */
  public boolean sendBatch(List<TracebackLogEntry> batch) {
    if (batch == null || batch.isEmpty()) {
      return true;
    }
    if (apiKey == null || apiKey.isBlank()) {
      log.debug("Skipping TraceBack log delivery: TRACEBACK_API_KEY is not configured");
      return false;
    }

    try {
      restClient
          .post()
          .uri(ingestUrl)
          .header(API_KEY_HEADER, apiKey)
          .contentType(MediaType.APPLICATION_JSON)
          .body(Map.of("logs", batch))
          .retrieve()
          .toBodilessEntity();
      return true;
    } catch (RestClientResponseException ex) {
      log.warn("TraceBack ingestion returned HTTP {}", ex.getStatusCode().value());
      return false;
    } catch (RestClientException ex) {
      log.warn("TraceBack ingestion unavailable: {}", ex.getClass().getSimpleName());
      return false;
    }
  }
}
