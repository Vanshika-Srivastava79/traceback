package com.traceback.tracebackapi.internalapi;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.traceback.tracebackapi.auth.ApiKey;
import com.traceback.tracebackapi.auth.ApiKeyHasher;
import com.traceback.tracebackapi.auth.ApiKeyRepository;
import com.traceback.tracebackapi.incident.Incident;
import com.traceback.tracebackapi.incident.Incident.AnomalyKind;
import com.traceback.tracebackapi.incident.Incident.IncidentSeverity;
import com.traceback.tracebackapi.incident.Incident.IncidentStatus;
import com.traceback.tracebackapi.incident.IncidentRepository;
import com.traceback.tracebackapi.ingest.LogEvent;
import com.traceback.tracebackapi.ingest.LogEventRepository;
import com.traceback.tracebackapi.metrics.MetricsMinuteRepository;
import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest(
    properties = {
      "traceback.evidence.max-patterns=2",
      "traceback.evidence.max-samples-per-pattern=2",
      "traceback.evidence.max-message-length=80"
    })
@AutoConfigureMockMvc
class InternalEvidenceControllerIntegrationTest {

  private static final String INTERNAL_TOKEN = "test-internal-token";
  private static final OffsetDateTime T0 =
      OffsetDateTime.of(2026, 12, 9, 10, 0, 0, 0, ZoneOffset.UTC);

  @Autowired private MockMvc mockMvc;
  @Autowired private IncidentRepository incidentRepository;
  @Autowired private MetricsMinuteRepository metricsMinuteRepository;
  @Autowired private LogEventRepository logEventRepository;
  @Autowired private ApiKeyRepository apiKeyRepository;
  @Autowired private ApiKeyHasher apiKeyHasher;
  @Autowired private JdbcTemplate jdbcTemplate;

  @BeforeEach
  void setUp() {
    incidentRepository.deleteAll();
    metricsMinuteRepository.deleteAll();
    logEventRepository.deleteAll();
    apiKeyRepository.deleteAll();
  }

  @Test
  void returnsRedactedBoundedEvidenceAndPreservesStoredLogs() throws Exception {
    Incident incident =
        new Incident(
            UUID.randomUUID(),
            "payment-service",
            AnomalyKind.ERROR_RATE,
            IncidentStatus.OPEN,
            IncidentSeverity.CRITICAL,
            T0.plusMinutes(20),
            null,
            0.02,
            0.01);
    incidentRepository.save(incident);

    insertMetric("payment-service", T0.plusMinutes(19), 100, 10, 120.0);
    insertMetric("payment-service", T0.plusMinutes(20), 100, 30, 350.0);
    insertMetric("other-service", T0.plusMinutes(20), 100, 50, 999.0);

    String secretMessage =
        "Auth failed for alice@example.com Bearer secretToken123 api_key=sk_live_999";
    String cardMessage = "Declined card 4111-2222-3333-4444 password=mySecretPass";

    List<LogEvent> events = new ArrayList<>();
    // Pattern A (3 occurrences -> capped at 2 samples), Pattern B (2 occurrences), Pattern C (1 occurrence -> dropped by max-patterns=2)
    for (int i = 0; i < 3; i++) {
      events.add(log("payment-service", T0.plusMinutes(20).plusSeconds(i), "hashA", secretMessage));
    }
    for (int i = 0; i < 2; i++) {
      events.add(log("payment-service", T0.plusMinutes(20).plusSeconds(10 + i), "hashB", cardMessage));
    }
    events.add(log("payment-service", T0.plusMinutes(20).plusSeconds(20), "hashC", "minor warn"));
    // Out-of-window and other-service logs must be excluded
    events.add(log("payment-service", T0.plusMinutes(1), "hashOld", "too old"));
    events.add(log("other-service", T0.plusMinutes(20), "hashOther", "wrong service"));
    logEventRepository.saveAll(events);

    String responseJson =
        mockMvc
            .perform(
                get("/internal/v1/incidents/{id}/evidence", incident.getId())
                    .header("X-Internal-Token", INTERNAL_TOKEN))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.incidentId").value(incident.getId().toString()))
            .andExpect(jsonPath("$.service").value("payment-service"))
            .andExpect(jsonPath("$.observedValue").value(0.30))
            .andExpect(jsonPath("$.metrics", hasSize(2)))
            .andExpect(jsonPath("$.metrics[0].ref", startsWith("metric:")))
            .andExpect(jsonPath("$.logPatterns", hasSize(2)))
            .andExpect(jsonPath("$.logPatterns[0].templateHash").value("hashA"))
            .andExpect(jsonPath("$.logPatterns[0].count").value(3))
            .andExpect(jsonPath("$.logPatterns[0].ref").value("pattern:hashA"))
            .andExpect(jsonPath("$.logPatterns[0].sampleMessages", hasSize(2)))
            .andReturn()
            .getResponse()
            .getContentAsString();

    assertThat(responseJson)
        .doesNotContain("alice@example.com")
        .doesNotContain("secretToken123")
        .doesNotContain("sk_live_999")
        .doesNotContain("4111-2222-3333-4444")
        .doesNotContain("mySecretPass")
        .doesNotContain(INTERNAL_TOKEN)
        .contains("[REDACTED_EMAIL]")
        .contains("Bearer [REDACTED]");

    // Original stored log messages in PostgreSQL must remain untouched
    assertThat(logEventRepository.findAll())
        .anyMatch(e -> secretMessage.equals(e.getMessage()));
  }

  @Test
  void capsLongRunningClosedIncidentMetricsAndRedactsExtendedSecretFormatsAndTruncates()
      throws Exception {
    OffsetDateTime openedAt = T0.plusMinutes(20);
    OffsetDateTime closedAt = openedAt.plusHours(4);
    Incident longIncident =
        new Incident(
            UUID.randomUUID(),
            "long-service",
            AnomalyKind.ERROR_RATE,
            IncidentStatus.CLOSED,
            IncidentSeverity.WARNING,
            openedAt,
            closedAt,
            0.01,
            0.005);
    incidentRepository.save(longIncident);

    // Seed 70 minutes of metrics from openedAt - 15m (T0+5m) through T0+74m
    for (int m = 5; m < 75; m++) {
      insertMetric("long-service", T0.plusMinutes(m), 50, 5, 100.0);
    }

    String extendedSecrets =
        "Basic dXNlcjpzZWNyZXQ= https://alice:s3cr3t@db.internal/pay "
            + "AIzaSyD1234567890abcdefghij sk-proj1234567890abcdefghij "
            + "ghp_1234567890abcdefghij123456 AKIA1234567890ABCDEF "
            + "password=\"my secret pass\" "
            + "x".repeat(120);
    logEventRepository.save(log("long-service", openedAt.plusSeconds(5), "hashExt", extendedSecrets));

    String json =
        mockMvc
            .perform(
                get("/internal/v1/incidents/{id}/evidence", longIncident.getId())
                    .header("X-Internal-Token", INTERNAL_TOKEN))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.windowStart").value("2026-12-09T10:05:00Z"))
            .andExpect(jsonPath("$.windowEnd").value("2026-12-09T11:05:00Z"))
            .andExpect(jsonPath("$.metrics", hasSize(60)))
            .andExpect(jsonPath("$.logPatterns", hasSize(1)))
            .andExpect(jsonPath("$.logPatterns[0].sampleMessages[0]", org.hamcrest.Matchers.endsWith("...")))
            .andReturn()
            .getResponse()
            .getContentAsString();

    assertThat(json)
        .doesNotContain("dXNlcjpzZWNyZXQ=")
        .doesNotContain("s3cr3t")
        .doesNotContain("AIzaSyD1234567890abcdefghij")
        .doesNotContain("sk-proj1234567890abcdefghij")
        .doesNotContain("ghp_1234567890abcdefghij123456")
        .doesNotContain("AKIA1234567890ABCDEF")
        .doesNotContain("my secret pass");

    // Stored message in PostgreSQL remains untouched
    assertThat(logEventRepository.findAll())
        .anyMatch(e -> extendedSecrets.equals(e.getMessage()));
  }

  @Test
  void rejectsMissingOrInvalidInternalTokenAndUnknownIncident() throws Exception {
    mockMvc
        .perform(get("/internal/v1/incidents/{id}/evidence", UUID.randomUUID()))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.status").value(401));

    mockMvc
        .perform(
            get("/internal/v1/incidents/{id}/evidence", UUID.randomUUID())
                .header("X-Internal-Token", "wrong-token"))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.status").value(401));

    mockMvc
        .perform(
            get("/internal/v1/incidents/{id}/evidence", UUID.randomUUID())
                .header("X-Internal-Token", INTERNAL_TOKEN))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.status").value(404));
  }

  @Test
  void existingDashboardAndIngestEndpointsRemainUnaffected() throws Exception {
    String basic =
        "Basic "
            + Base64.getEncoder()
                .encodeToString("test-admin:test-admin-password".getBytes(StandardCharsets.UTF_8));
    mockMvc
        .perform(get("/api/v1/incidents").header(HttpHeaders.AUTHORIZATION, basic))
        .andExpect(status().isOk());

    String apiKey = "tb_evidence_test_key_0123456789abcdef";
    apiKeyRepository.save(
        new ApiKey(
            UUID.randomUUID(),
            "test-app",
            apiKeyHasher.sha256Hex(apiKey),
            OffsetDateTime.now(ZoneOffset.UTC),
            false));
    String now = OffsetDateTime.now(ZoneOffset.UTC).toString();
    String body =
        """
        {"logs":[{"timestamp":"%s","service":"demo-shop","level":"INFO","message":"ok"}]}
        """
            .formatted(now);
    mockMvc
        .perform(
            post("/api/v1/logs")
                .header("X-API-Key", apiKey)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
        .andExpect(status().isAccepted());
  }

  private LogEvent log(String service, OffsetDateTime ts, String hash, String message) {
    return new LogEvent(
        UUID.randomUUID(), ts, ts, service, "ERROR", message, hash, 500, 100L, null, null);
  }

  private void insertMetric(
      String service, OffsetDateTime minuteTs, long total, long failed, Double p95Ms) {
    jdbcTemplate.update(
        """
        INSERT INTO metrics_minute (service, minute_ts, total, failed, count_4xx, count_5xx, p50_ms, p95_ms)
        VALUES (?, ?, ?, ?, 0, ?, ?, ?)
        """,
        service,
        minuteTs,
        total,
        failed,
        failed,
        p95Ms,
        p95Ms);
  }
}
