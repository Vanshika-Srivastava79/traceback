package com.traceback.tracebackapi.ingest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.traceback.tracebackapi.auth.ApiKey;
import com.traceback.tracebackapi.auth.ApiKeyHasher;
import com.traceback.tracebackapi.auth.ApiKeyRepository;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
class LogIngestControllerIntegrationTest {

  private static final String TEST_API_KEY = "tb_integration_test_key_0123456789abcdef";

  @Autowired private MockMvc mockMvc;
  @Autowired private LogEventRepository logEventRepository;
  @Autowired private ApiKeyRepository apiKeyRepository;
  @Autowired private ApiKeyHasher apiKeyHasher;

  @BeforeEach
  void setUp() {
    logEventRepository.deleteAll();
    apiKeyRepository.deleteAll();
    String keyHash = apiKeyHasher.sha256Hex(TEST_API_KEY);
    apiKeyRepository.save(
        new ApiKey(UUID.randomUUID(), "integration-test", keyHash, OffsetDateTime.now(ZoneOffset.UTC), false));
  }

  @Test
  void acceptsValidBatchAndPersistsToPostgres() throws Exception {
    String now = OffsetDateTime.now(ZoneOffset.UTC).toString();
    String body =
        """
        {
          "logs": [
            {"timestamp":"%s","service":"payment-service","level":"ERROR","message":"Timeout calling gateway","httpStatus":504,"durationMs":5000,"traceId":"t-1","version":"1.0.0"},
            {"timestamp":"%s","service":"payment-service","level":"INFO","message":"Health check ok"}
          ]
        }
        """
            .formatted(now, now);

    mockMvc
        .perform(
            post("/api/v1/logs")
                .header("X-API-Key", TEST_API_KEY)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
        .andExpect(status().isAccepted())
        .andExpect(jsonPath("$.accepted").value(2));

    List<LogEvent> saved = logEventRepository.findAll();
    assertThat(saved).hasSize(2);
    assertThat(saved).allSatisfy(event -> {
      assertThat(event.getId()).isNotNull();
      assertThat(event.getReceivedAt()).isNotNull();
      assertThat(event.getService()).isEqualTo("payment-service");
      assertThat(event.getTemplateHash()).matches("^[0-9a-f]{64}$");
    });
  }

  @Test
  void groupsSamePatternPerServiceAndIsolatesAcrossServices() throws Exception {
    String now = OffsetDateTime.now(ZoneOffset.UTC).toString();
    String msg1 = "Timeout after 1200ms calling gateway for order 101";
    String msg2 = "Timeout after 5400ms calling gateway for order 999";
    String body =
        """
        {
          "logs": [
            {"timestamp":"%s","service":"payment-service","level":"ERROR","message":"%s"},
            {"timestamp":"%s","service":"payment-service","level":"ERROR","message":"%s"},
            {"timestamp":"%s","service":"order-service","level":"ERROR","message":"%s"}
          ]
        }
        """
            .formatted(now, msg1, now, msg2, now, msg1);

    mockMvc
        .perform(
            post("/api/v1/logs")
                .header("X-API-Key", TEST_API_KEY)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
        .andExpect(status().isAccepted())
        .andExpect(jsonPath("$.accepted").value(3));

    List<LogEvent> saved = logEventRepository.findAll();
    assertThat(saved).hasSize(3);
    assertThat(saved).allSatisfy(e -> assertThat(e.getTemplateHash()).matches("^[0-9a-f]{64}$"));

    List<LogEvent> paymentLogs =
        saved.stream().filter(e -> "payment-service".equals(e.getService())).toList();
    LogEvent orderLog =
        saved.stream().filter(e -> "order-service".equals(e.getService())).findFirst().orElseThrow();

    assertThat(paymentLogs).hasSize(2);
    assertThat(paymentLogs.get(0).getTemplateHash()).isEqualTo(paymentLogs.get(1).getTemplateHash());
    assertThat(paymentLogs).extracting(LogEvent::getMessage).containsExactlyInAnyOrder(msg1, msg2);
    assertThat(orderLog.getMessage()).isEqualTo(msg1);
    assertThat(orderLog.getTemplateHash()).isNotEqualTo(paymentLogs.get(0).getTemplateHash());
  }

  @Test
  void rejectsMissingOrInvalidApiKeyWith401() throws Exception {
    String body =
        """
        {"logs":[{"timestamp":"%s","service":"demo-shop","level":"INFO","message":"hello"}]}
        """
            .formatted(OffsetDateTime.now(ZoneOffset.UTC).toString());

    mockMvc
        .perform(post("/api/v1/logs").contentType(MediaType.APPLICATION_JSON).content(body))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.status").value(401));

    mockMvc
        .perform(
            post("/api/v1/logs")
                .header("X-API-Key", "invalid-key")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.status").value(401));

    assertThat(logEventRepository.count()).isZero();
  }

  @Test
  void rejectsInvalidBatchLevelAndTimestampWith400() throws Exception {
    String now = OffsetDateTime.now(ZoneOffset.UTC).toString();
    String tooOld = OffsetDateTime.now(ZoneOffset.UTC).minusHours(25).toString();

    mockMvc
        .perform(
            post("/api/v1/logs")
                .header("X-API-Key", TEST_API_KEY)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"logs\":[]}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.status").value(400));

    mockMvc
        .perform(
            post("/api/v1/logs")
                .header("X-API-Key", TEST_API_KEY)
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {"logs":[{"timestamp":"%s","service":"demo-shop","level":"UNKNOWN","message":"bad"}]}
                    """
                        .formatted(now)))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.status").value(400));

    mockMvc
        .perform(
            post("/api/v1/logs")
                .header("X-API-Key", TEST_API_KEY)
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {"logs":[{"timestamp":"%s","service":"demo-shop","level":"INFO","message":"old"}]}
                    """
                        .formatted(tooOld)))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.status").value(400));

    assertThat(logEventRepository.count()).isZero();
  }

  @Test
  void rejectsOversizedPayloadWith413() throws Exception {
    String hugeMessage = "x".repeat(1_100_000);
    String body =
        """
        {"logs":[{"timestamp":"%s","service":"demo-shop","level":"INFO","message":"%s"}]}
        """
            .formatted(OffsetDateTime.now(ZoneOffset.UTC).toString(), hugeMessage);

    mockMvc
        .perform(
            post("/api/v1/logs")
                .header("X-API-Key", TEST_API_KEY)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
        .andExpect(status().is(413))
        .andExpect(jsonPath("$.status").value(413));

    assertThat(logEventRepository.count()).isZero();
  }
}
