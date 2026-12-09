package com.traceback.tracebackapi.incident;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.traceback.tracebackapi.auth.ApiKey;
import com.traceback.tracebackapi.auth.ApiKeyHasher;
import com.traceback.tracebackapi.auth.ApiKeyRepository;
import com.traceback.tracebackapi.incident.Incident.AnomalyKind;
import com.traceback.tracebackapi.incident.Incident.IncidentSeverity;
import com.traceback.tracebackapi.incident.Incident.IncidentStatus;
import com.traceback.tracebackapi.metrics.MetricsMinuteRepository;
import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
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

@SpringBootTest
@AutoConfigureMockMvc
class IncidentControllerIntegrationTest {

  private static final OffsetDateTime T0 =
      OffsetDateTime.of(2026, 12, 9, 10, 0, 0, 0, ZoneOffset.UTC);
  private static final String VALID_BASIC =
      "Basic "
          + Base64.getEncoder()
              .encodeToString("test-admin:test-admin-password".getBytes(StandardCharsets.UTF_8));

  @Autowired private MockMvc mockMvc;
  @Autowired private IncidentRepository incidentRepository;
  @Autowired private MetricsMinuteRepository metricsMinuteRepository;
  @Autowired private ApiKeyRepository apiKeyRepository;
  @Autowired private ApiKeyHasher apiKeyHasher;
  @Autowired private JdbcTemplate jdbcTemplate;

  @BeforeEach
  void setUp() {
    incidentRepository.deleteAll();
    metricsMinuteRepository.deleteAll();
    apiKeyRepository.deleteAll();
  }

  @Test
  void listsIncidentsSortedPaginatedAndFiltered() throws Exception {
    Incident i1 =
        new Incident(
            UUID.randomUUID(),
            "payment-service",
            AnomalyKind.ERROR_RATE,
            IncidentStatus.OPEN,
            IncidentSeverity.CRITICAL,
            T0.plusMinutes(10),
            null,
            0.01,
            0.005);
    Incident i2 =
        new Incident(
            UUID.randomUUID(),
            "payment-service",
            AnomalyKind.LATENCY_P95,
            IncidentStatus.CLOSED,
            IncidentSeverity.WARNING,
            T0.plusMinutes(20),
            T0.plusMinutes(25),
            120.0,
            15.0);
    Incident i3 =
        new Incident(
            UUID.randomUUID(),
            "order-service",
            AnomalyKind.ERROR_RATE,
            IncidentStatus.OPEN,
            IncidentSeverity.WARNING,
            T0.plusMinutes(30),
            null,
            0.02,
            0.01);
    incidentRepository.saveAll(List.of(i1, i2, i3));

    // Default pagination (page=0, size=20) sorted by openedAt DESC: i3, i2, i1
    mockMvc
        .perform(get("/api/v1/incidents").header(HttpHeaders.AUTHORIZATION, VALID_BASIC))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.page").value(0))
        .andExpect(jsonPath("$.size").value(20))
        .andExpect(jsonPath("$.totalElements").value(3))
        .andExpect(jsonPath("$.totalPages").value(1))
        .andExpect(jsonPath("$.items", hasSize(3)))
        .andExpect(jsonPath("$.items[0].id").value(i3.getId().toString()))
        .andExpect(jsonPath("$.items[1].id").value(i2.getId().toString()))
        .andExpect(jsonPath("$.items[2].id").value(i1.getId().toString()));

    // Custom page and size
    mockMvc
        .perform(
            get("/api/v1/incidents")
                .param("page", "1")
                .param("size", "2")
                .header(HttpHeaders.AUTHORIZATION, VALID_BASIC))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.page").value(1))
        .andExpect(jsonPath("$.size").value(2))
        .andExpect(jsonPath("$.totalElements").value(3))
        .andExpect(jsonPath("$.totalPages").value(2))
        .andExpect(jsonPath("$.items", hasSize(1)))
        .andExpect(jsonPath("$.items[0].id").value(i1.getId().toString()));

    // Individual & combined filters (case-insensitive status)
    mockMvc
        .perform(
            get("/api/v1/incidents")
                .param("service", "payment-service")
                .header(HttpHeaders.AUTHORIZATION, VALID_BASIC))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items", hasSize(2)));

    mockMvc
        .perform(
            get("/api/v1/incidents")
                .param("status", "open")
                .header(HttpHeaders.AUTHORIZATION, VALID_BASIC))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items", hasSize(2)));

    mockMvc
        .perform(
            get("/api/v1/incidents")
                .param("severity", "CRITICAL")
                .header(HttpHeaders.AUTHORIZATION, VALID_BASIC))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items", hasSize(1)))
        .andExpect(jsonPath("$.items[0].id").value(i1.getId().toString()));

    mockMvc
        .perform(
            get("/api/v1/incidents")
                .param("service", "payment-service")
                .param("status", "OPEN")
                .param("severity", "CRITICAL")
                .header(HttpHeaders.AUTHORIZATION, VALID_BASIC))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items", hasSize(1)))
        .andExpect(jsonPath("$.items[0].id").value(i1.getId().toString()));

    // Empty result
    mockMvc
        .perform(
            get("/api/v1/incidents")
                .param("service", "missing-service")
                .header(HttpHeaders.AUTHORIZATION, VALID_BASIC))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items", hasSize(0)))
        .andExpect(jsonPath("$.totalElements").value(0));
  }

  @Test
  void getsIncidentDetailWithObservedValueAndHandlesMissingOrInvalidIds() throws Exception {
    Incident errorIncident =
        new Incident(
            UUID.randomUUID(),
            "payment-service",
            AnomalyKind.ERROR_RATE,
            IncidentStatus.OPEN,
            IncidentSeverity.CRITICAL,
            T0.plusMinutes(10),
            null,
            0.01,
            0.005);
    Incident latencyIncident =
        new Incident(
            UUID.randomUUID(),
            "checkout-service",
            AnomalyKind.LATENCY_P95,
            IncidentStatus.OPEN,
            IncidentSeverity.WARNING,
            T0.plusMinutes(20),
            null,
            100.0,
            10.0);
    Incident noMetricIncident =
        new Incident(
            UUID.randomUUID(),
            "orphan-service",
            AnomalyKind.ERROR_RATE,
            IncidentStatus.OPEN,
            IncidentSeverity.WARNING,
            T0.plusMinutes(30),
            null,
            0.0,
            0.0);
    incidentRepository.saveAll(List.of(errorIncident, latencyIncident, noMetricIncident));

    insertMetric("payment-service", T0.plusMinutes(10), 100, 25, 150.0);
    insertMetric("checkout-service", T0.plusMinutes(20), 50, 0, 850.0);

    mockMvc
        .perform(
            get("/api/v1/incidents/{id}", errorIncident.getId())
                .header(HttpHeaders.AUTHORIZATION, VALID_BASIC))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.id").value(errorIncident.getId().toString()))
        .andExpect(jsonPath("$.service").value("payment-service"))
        .andExpect(jsonPath("$.kind").value("ERROR_RATE"))
        .andExpect(jsonPath("$.status").value("OPEN"))
        .andExpect(jsonPath("$.severity").value("CRITICAL"))
        .andExpect(jsonPath("$.baselineMean").value(0.01))
        .andExpect(jsonPath("$.baselineStd").value(0.005))
        .andExpect(jsonPath("$.observedValue").value(0.25));

    mockMvc
        .perform(
            get("/api/v1/incidents/{id}", latencyIncident.getId())
                .header(HttpHeaders.AUTHORIZATION, VALID_BASIC))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.observedValue").value(850.0));

    mockMvc
        .perform(
            get("/api/v1/incidents/{id}", noMetricIncident.getId())
                .header(HttpHeaders.AUTHORIZATION, VALID_BASIC))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.observedValue").value(nullValue()));

    // Unknown UUID -> 404
    mockMvc
        .perform(
            get("/api/v1/incidents/{id}", UUID.randomUUID())
                .header(HttpHeaders.AUTHORIZATION, VALID_BASIC))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.status").value(404))
        .andExpect(jsonPath("$.error").value("Not Found"))
        .andExpect(jsonPath("$.message").value("Incident not found"));

    // Invalid UUID -> 400
    mockMvc
        .perform(get("/api/v1/incidents/not-a-uuid").header(HttpHeaders.AUTHORIZATION, VALID_BASIC))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.status").value(400));
  }

  @Test
  void rejectsInvalidQueryParametersWith400() throws Exception {
    for (String[] pair :
        List.of(
            new String[] {"status", "bogus"},
            new String[] {"severity", "bogus"},
            new String[] {"page", "-1"},
            new String[] {"size", "0"},
            new String[] {"size", "101"})) {
      mockMvc
          .perform(
              get("/api/v1/incidents")
                  .param(pair[0], pair[1])
                  .header(HttpHeaders.AUTHORIZATION, VALID_BASIC))
          .andExpect(status().isBadRequest())
          .andExpect(jsonPath("$.status").value(400))
          .andExpect(jsonPath("$.error").value("Bad Request"));
    }
  }

  @Test
  void enforcesHttpBasicAuthWithoutAffectingIngestOrActuator() throws Exception {
    // Missing credentials on list and detail
    mockMvc
        .perform(get("/api/v1/incidents"))
        .andExpect(status().isUnauthorized())
        .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, containsString("Basic")))
        .andExpect(jsonPath("$.status").value(401));

    mockMvc
        .perform(get("/api/v1/incidents/{id}", UUID.randomUUID()))
        .andExpect(status().isUnauthorized())
        .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, containsString("Basic")))
        .andExpect(jsonPath("$.status").value(401));

    // Wrong credentials
    String wrongBasic =
        "Basic "
            + Base64.getEncoder()
                .encodeToString("test-admin:wrong-pass".getBytes(StandardCharsets.UTF_8));
    mockMvc
        .perform(get("/api/v1/incidents").header(HttpHeaders.AUTHORIZATION, wrongBasic))
        .andExpect(status().isUnauthorized())
        .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, containsString("Basic")))
        .andExpect(jsonPath("$.status").value(401));

    // Malformed credentials (non-Basic, invalid Base64, missing colon)
    String noColonBasic =
        "Basic "
            + Base64.getEncoder().encodeToString("justuser".getBytes(StandardCharsets.UTF_8));
    for (String headerVal : List.of("Bearer abc", "Basic !!!not-base64!!!", noColonBasic)) {
      mockMvc
          .perform(get("/api/v1/incidents").header(HttpHeaders.AUTHORIZATION, headerVal))
          .andExpect(status().isUnauthorized())
          .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, containsString("Basic")))
          .andExpect(jsonPath("$.status").value(401));
    }

    // Actuator health remains accessible without dashboard credentials
    mockMvc.perform(get("/actuator/health")).andExpect(status().isOk());

    // Log ingestion remains protected only by X-API-Key
    String apiKey = "tb_incident_test_key_0123456789abcdef";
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
        .andExpect(status().isAccepted())
        .andExpect(jsonPath("$.accepted").value(1));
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
