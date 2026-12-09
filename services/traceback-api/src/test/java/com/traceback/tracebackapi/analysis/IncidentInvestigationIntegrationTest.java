package com.traceback.tracebackapi.analysis;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.sun.net.httpserver.HttpServer;
import com.traceback.tracebackapi.analysis.AiServiceClient.AiInvestigationResult;
import com.traceback.tracebackapi.analysis.AiServiceClient.AiServiceException;
import com.traceback.tracebackapi.analysis.IncidentAnalysis.ConfidenceLevel;
import com.traceback.tracebackapi.analysis.dto.InvestigationResponse;
import com.traceback.tracebackapi.analysis.dto.InvestigationResponse.EvidenceRef;
import com.traceback.tracebackapi.incident.Incident;
import com.traceback.tracebackapi.incident.Incident.AnomalyKind;
import com.traceback.tracebackapi.incident.Incident.IncidentSeverity;
import com.traceback.tracebackapi.incident.Incident.IncidentStatus;
import com.traceback.tracebackapi.incident.IncidentRepository;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.client.RestClient;

@SpringBootTest
@AutoConfigureMockMvc
class IncidentInvestigationIntegrationTest {

  private static final String VALID_BASIC =
      "Basic "
          + Base64.getEncoder()
              .encodeToString("test-admin:test-admin-password".getBytes(StandardCharsets.UTF_8));

  @Autowired private MockMvc mockMvc;
  @Autowired private IncidentRepository incidentRepository;
  @Autowired private IncidentAnalysisRepository analysisRepository;
  @Autowired private IncidentInvestigationService investigationService;

  @MockitoBean private AiServiceClient aiServiceClient;

  @BeforeEach
  void setUp() {
    analysisRepository.deleteAll();
    incidentRepository.deleteAll();
  }

  private Incident saveOpenIncident() {
    return incidentRepository.save(
        new Incident(
            UUID.randomUUID(),
            "payment-service",
            AnomalyKind.ERROR_RATE,
            IncidentStatus.OPEN,
            IncidentSeverity.CRITICAL,
            OffsetDateTime.now(ZoneOffset.UTC).minusMinutes(5),
            null,
            0.01,
            0.005));
  }

  @Test
  void investigatesIncidentPersistsResultAndReturnsCachedOnRepeat() throws Exception {
    Incident incident = saveOpenIncident();
    AiInvestigationResult aiResult =
        new AiInvestigationResult(
            incident.getId(),
            "Database connection pool exhausted",
            "Error logs show pool timeouts matching the 30% spike.",
            List.of(new EvidenceRef("metric", "metric:2026-12-09T10:00:00Z", "30% failure rate")),
            "Increase Hikari max pool size and inspect slow queries.",
            ConfidenceLevel.HIGH,
            false,
            "gemini-2.5-flash");
    when(aiServiceClient.investigate(incident.getId())).thenReturn(aiResult);

    // 1st call: triggers AI service and persists
    mockMvc
        .perform(
            post("/api/v1/incidents/{id}/investigate", incident.getId())
                .header(HttpHeaders.AUTHORIZATION, VALID_BASIC))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.incidentId").value(incident.getId().toString()))
        .andExpect(jsonPath("$.cause").value("Database connection pool exhausted"))
        .andExpect(jsonPath("$.confidence").value("HIGH"))
        .andExpect(jsonPath("$.cached").value(false))
        .andExpect(jsonPath("$.evidence[0].ref").value("metric:2026-12-09T10:00:00Z"));

    // 2nd call: returns cached result without calling AI service again
    mockMvc
        .perform(
            post("/api/v1/incidents/{id}/investigate", incident.getId())
                .header(HttpHeaders.AUTHORIZATION, VALID_BASIC))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.cached").value(true))
        .andExpect(jsonPath("$.cause").value("Database connection pool exhausted"));

    verify(aiServiceClient, times(1)).investigate(incident.getId());
    assertThat(analysisRepository.findByIncidentId(incident.getId())).isPresent();
  }

  @Test
  void preventsDuplicateConcurrentInvestigationsForSameIncident() throws Exception {
    Incident incident = saveOpenIncident();
    AtomicInteger calls = new AtomicInteger(0);
    CountDownLatch started = new CountDownLatch(1);
    doAnswer(
            inv -> {
              calls.incrementAndGet();
              started.countDown();
              Thread.sleep(100);
              return new AiInvestigationResult(
                  incident.getId(),
                  "Timeout spike",
                  "Downstream gateway timed out.",
                  List.of(),
                  "Check gateway health.",
                  ConfidenceLevel.MEDIUM,
                  false,
                  "gemini-2.5-flash");
            })
        .when(aiServiceClient)
        .investigate(incident.getId());

    ExecutorService pool = Executors.newFixedThreadPool(2);
    try {
      Callable<InvestigationResponse> task = () -> investigationService.investigate(incident.getId());
      Future<InvestigationResponse> f1 = pool.submit(task);
      started.await();
      Future<InvestigationResponse> f2 = pool.submit(task);

      InvestigationResponse r1 = f1.get();
      InvestigationResponse r2 = f2.get();
      assertThat(calls.get()).isEqualTo(1);
      assertThat(List.of(r1.cached(), r2.cached())).containsExactlyInAnyOrder(false, true);
    } finally {
      pool.shutdownNow();
    }
  }

  @Test
  void enforcesAuthNotFoundInvalidUuidAndMapsAiServiceFailures() throws Exception {
    Incident incident = saveOpenIncident();

    // Missing auth -> 401
    mockMvc
        .perform(post("/api/v1/incidents/{id}/investigate", incident.getId()))
        .andExpect(status().isUnauthorized());

    // Unknown incident -> 404
    mockMvc
        .perform(
            post("/api/v1/incidents/{id}/investigate", UUID.randomUUID())
                .header(HttpHeaders.AUTHORIZATION, VALID_BASIC))
        .andExpect(status().isNotFound());

    // Invalid UUID -> 400
    mockMvc
        .perform(
            post("/api/v1/incidents/not-a-uuid/investigate")
                .header(HttpHeaders.AUTHORIZATION, VALID_BASIC))
        .andExpect(status().isBadRequest());

    // AI service failure -> 503 without leaking secrets
    when(aiServiceClient.investigate(any()))
        .thenThrow(new AiServiceException(503, "AI service unavailable"));
    mockMvc
        .perform(
            post("/api/v1/incidents/{id}/investigate", incident.getId())
                .header(HttpHeaders.AUTHORIZATION, VALID_BASIC))
        .andExpect(status().isServiceUnavailable())
        .andExpect(jsonPath("$.status").value(503))
        .andExpect(jsonPath("$.message").value("AI service unavailable"));
  }

  @Test
  void aiServiceClientSendsTokenAndHandlesHttpErrorsAndTimeouts() throws IOException {
    UUID incidentId = UUID.randomUUID();
    HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    server.start();
    try {
      int port = server.getAddress().getPort();
      String baseUrl = "http://127.0.0.1:" + port;

      // 1. Valid response & X-AI-Service-Token header verification
      server.createContext(
          "/investigate",
          exchange -> {
            String token = exchange.getRequestHeaders().getFirst("X-AI-Service-Token");
            if (!"test-ai-service-token".equals(token)) {
              exchange.sendResponseHeaders(401, -1);
              exchange.close();
              return;
            }
            byte[] resp =
                ("""
                {"incidentId":"%s","cause":"DB slow","explanation":"Slow SQL","evidence":[],"fix":"Add index","confidence":"HIGH","unsure":false,"model":"gemini-2.5-flash"}
                """
                        .formatted(incidentId))
                    .getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, resp.length);
            exchange.getResponseBody().write(resp);
            exchange.close();
          });

      AiServiceClient client = new AiServiceClient(baseUrl, "test-ai-service-token", 1000, 1000);
      AiInvestigationResult ok = client.investigate(incidentId);
      assertThat(ok.cause()).isEqualTo("DB slow");

      // 2. Missing service token -> 503
      AiServiceClient noToken = new AiServiceClient(baseUrl, "", 1000, 1000);
      assertThatThrownBy(() -> noToken.investigate(incidentId))
          .isInstanceOf(AiServiceException.class)
          .extracting(e -> ((AiServiceException) e).getStatusCode())
          .isEqualTo(503);

      // 3. Invalid JSON / 502 from Python -> 502
      server.removeContext("/investigate");
      server.createContext(
          "/investigate",
          exchange -> {
            byte[] bad = "{\"cause\":\"incomplete\"}".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, bad.length);
            exchange.getResponseBody().write(bad);
            exchange.close();
          });
      assertThatThrownBy(() -> client.investigate(incidentId))
          .isInstanceOf(AiServiceException.class)
          .extracting(e -> ((AiServiceException) e).getStatusCode())
          .isEqualTo(502);

      // 4. Connection refused -> 503
      AiServiceClient unreachable =
          new AiServiceClient("http://127.0.0.1:1", "test-ai-service-token", 500, 500);
      assertThatThrownBy(() -> unreachable.investigate(incidentId))
          .isInstanceOf(AiServiceException.class)
          .extracting(e -> ((AiServiceException) e).getStatusCode())
          .isEqualTo(503);
    } finally {
      server.stop(0);
    }
  }
}
