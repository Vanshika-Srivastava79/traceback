package com.traceback.tracebackapi.auth;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

class InternalTokenAuthFilterTest {

  private static final String VALID_TOKEN = "test-internal-token";

  private MockMvc mockMvcWithToken(String configuredToken) {
    InternalTokenAuthFilter filter = new InternalTokenAuthFilter(configuredToken);
    return MockMvcBuilders.standaloneSetup(new DummyController()).addFilters(filter).build();
  }

  @Test
  void rejectsMissingOrWrongTokenWith401() throws Exception {
    MockMvc mockMvc = mockMvcWithToken(VALID_TOKEN);

    mockMvc
        .perform(get("/internal/v1/evidence"))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.status").value(401))
        .andExpect(jsonPath("$.message").value("Invalid or missing internal token"));

    mockMvc
        .perform(get("/internal/v1/evidence").header("X-Internal-Token", "wrong-token"))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.status").value(401));
  }

  @Test
  void allowsCorrectToken() throws Exception {
    MockMvc mockMvc = mockMvcWithToken(VALID_TOKEN);

    mockMvc
        .perform(get("/internal/v1/evidence").header("X-Internal-Token", VALID_TOKEN))
        .andExpect(status().isOk());
  }

  @Test
  void failsClosedWhenConfiguredTokenIsMissingOrBlank() throws Exception {
    for (String missing : new String[] {null, "", "   "}) {
      MockMvc mockMvc = mockMvcWithToken(missing);
      mockMvc
          .perform(get("/internal/v1/evidence").header("X-Internal-Token", "any-token"))
          .andExpect(status().isUnauthorized())
          .andExpect(jsonPath("$.status").value(401));
    }
  }

  @Test
  void doesNotFilterPublicIngestDashboardOrActuatorRoutes() throws Exception {
    MockMvc mockMvc = mockMvcWithToken(VALID_TOKEN);

    mockMvc.perform(post("/api/v1/logs")).andExpect(status().isOk());
    mockMvc.perform(get("/api/v1/incidents")).andExpect(status().isOk());
    mockMvc.perform(get("/actuator/health")).andExpect(status().isOk());
  }

  @RestController
  static class DummyController {
    @GetMapping("/internal/v1/evidence")
    String internal() {
      return "ok";
    }

    @PostMapping("/api/v1/logs")
    String logs() {
      return "ok";
    }

    @GetMapping("/api/v1/incidents")
    String incidents() {
      return "ok";
    }

    @GetMapping("/actuator/health")
    String health() {
      return "ok";
    }
  }
}
