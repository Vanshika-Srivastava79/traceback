package com.traceback.tracebackapi.auth;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.traceback.tracebackapi.ingest.LogIngestController;
import com.traceback.tracebackapi.ingest.LogIngestService;
import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class ApiKeyAuthFilterTest {

  private static final String VALID_KEY = "tb_test_key_with_sufficient_entropy_12345";
  private static final String VALID_BODY =
      """
      {"logs":[{"timestamp":"%s","service":"demo-shop","level":"INFO","message":"ok"}]}
      """
          .formatted(OffsetDateTime.now().toString());

  private ApiKeyRepository apiKeyRepository;
  private LogIngestService logIngestService;
  private ApiKeyHasher apiKeyHasher;
  private MockMvc mockMvc;

  @BeforeEach
  void setUp() {
    apiKeyRepository = mock(ApiKeyRepository.class);
    logIngestService = mock(LogIngestService.class);
    apiKeyHasher = new ApiKeyHasher();
    ApiKeyAuthFilter filter = new ApiKeyAuthFilter(apiKeyRepository, apiKeyHasher, 60);
    mockMvc =
        MockMvcBuilders.standaloneSetup(new LogIngestController(logIngestService))
            .addFilters(filter)
            .build();
  }

  @Test
  void allowsValidApiKey() throws Exception {
    String hash = apiKeyHasher.sha256Hex(VALID_KEY);
    when(apiKeyRepository.findByKeyHashAndRevokedFalse(hash))
        .thenReturn(Optional.of(new ApiKey(UUID.randomUUID(), "demo", hash, OffsetDateTime.now(), false)));
    when(logIngestService.ingestBatch(any())).thenReturn(1);

    mockMvc
        .perform(post("/api/v1/logs").header("X-API-Key", VALID_KEY).contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
        .andExpect(status().isAccepted())
        .andExpect(jsonPath("$.accepted").value(1));
  }

  @Test
  void rejectsMissingApiKeyWith401() throws Exception {
    mockMvc
        .perform(post("/api/v1/logs").contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.status").value(401));
    verifyNoInteractions(apiKeyRepository, logIngestService);
  }

  @Test
  void rejectsInvalidOrRevokedApiKeyWith401() throws Exception {
    when(apiKeyRepository.findByKeyHashAndRevokedFalse(any())).thenReturn(Optional.empty());

    mockMvc
        .perform(post("/api/v1/logs").header("X-API-Key", "wrong-key").contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.message").value("Invalid or missing API key"));
    verifyNoInteractions(logIngestService);
  }

  @Test
  void enforcesPerKeyRateLimitOf60RequestsPerMinute() throws Exception {
    String hash = apiKeyHasher.sha256Hex(VALID_KEY);
    when(apiKeyRepository.findByKeyHashAndRevokedFalse(hash))
        .thenReturn(Optional.of(new ApiKey(UUID.randomUUID(), "demo", hash, OffsetDateTime.now(), false)));
    when(logIngestService.ingestBatch(any())).thenReturn(1);

    for (int i = 0; i < 60; i++) {
      mockMvc
          .perform(post("/api/v1/logs").header("X-API-Key", VALID_KEY).contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
          .andExpect(status().isAccepted());
    }

    mockMvc
        .perform(post("/api/v1/logs").header("X-API-Key", VALID_KEY).contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
        .andExpect(status().isTooManyRequests())
        .andExpect(jsonPath("$.status").value(429));
  }

  @Test
  void doesNotFilterActuatorEndpoints() throws Exception {
    mockMvc.perform(get("/actuator/health")).andExpect(status().isNotFound());
    verifyNoInteractions(apiKeyRepository);
  }
}
