package com.traceback.demoshop.shop;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.traceback.demoshop.demo.FailureScenario;
import com.traceback.demoshop.demo.ScenarioStateService;
import com.traceback.demoshop.logging.TracebackLogBuffer;
import com.traceback.demoshop.logging.TracebackLogClient;
import com.traceback.demoshop.logging.TracebackLogEntry;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest
@AutoConfigureMockMvc
class ShopControllerTest {

  @Autowired private MockMvc mockMvc;
  @Autowired private ObjectMapper objectMapper;
  @Autowired private ScenarioStateService scenarioStateService;
  @Autowired private TracebackLogBuffer logBuffer;

  @MockitoBean private TracebackLogClient logClient;

  @BeforeEach
  void setUp() {
    scenarioStateService.deactivateAll();
    // Drain any buffered logs from previous test
    while (logBuffer.flush() > 0) {}
    when(logClient.sendBatch(anyList())).thenReturn(true);
  }

  @Test
  void healthAndProductCatalogWork() throws Exception {
    mockMvc
        .perform(get("/health"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("UP"))
        .andExpect(jsonPath("$.service").value("demo-shop"));

    mockMvc
        .perform(get("/api/products"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].id").value("prod-1"))
        .andExpect(jsonPath("$.length()").value(5));
  }

  @Test
  void completeHappyPathCartCheckoutPaymentRefundAndLogFlush() throws Exception {
    String cartId = createCart("prod-1", 2);
    String orderId = checkout(cartId);

    mockMvc
        .perform(
            post("/api/payments")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"orderId\":\"%s\",\"paymentMethod\":\"CARD\"}".formatted(orderId)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.orderId").value(orderId))
        .andExpect(jsonPath("$.status").value("PAID"));

    mockMvc
        .perform(
            post("/api/refunds")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"orderId\":\"%s\",\"reason\":\"Customer request\"}".formatted(orderId)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.orderId").value(orderId))
        .andExpect(jsonPath("$.status").value("REFUNDED"));

    int flushed = logBuffer.flush();
    assertThat(flushed).isGreaterThanOrEqualTo(4);

    @SuppressWarnings("unchecked")
    ArgumentCaptor<List<TracebackLogEntry>> captor = ArgumentCaptor.forClass(List.class);
    verify(logClient, atLeastOnce()).sendBatch(captor.capture());
    assertThat(captor.getValue())
        .allSatisfy(
            entry -> {
              assertThat(entry.service()).isEqualTo("demo-shop");
              assertThat(entry.version()).isEqualTo("1.0.0-test");
              assertThat(entry.traceId()).isNotBlank();
              assertThat(entry.timestamp()).isNotNull();
            });
  }

  @Test
  void paymentGatewayTimeoutAndHttp500ScenariosActivateAndDeactivate() throws Exception {
    String orderId = checkout(createCart("prod-2", 1));

    mockMvc
        .perform(post("/api/demo/scenarios/PAYMENT_GATEWAY_TIMEOUT/activate"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.PAYMENT_GATEWAY_TIMEOUT").value(true));

    mockMvc
        .perform(
            post("/api/payments")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"orderId\":\"%s\",\"paymentMethod\":\"CARD\"}".formatted(orderId)))
        .andExpect(status().isGatewayTimeout())
        .andExpect(jsonPath("$.status").value(504));

    mockMvc
        .perform(post("/api/demo/scenarios/PAYMENT_GATEWAY_TIMEOUT/deactivate"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.PAYMENT_GATEWAY_TIMEOUT").value(false));

    mockMvc
        .perform(post("/api/demo/scenarios/PAYMENT_HTTP_500/activate"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.PAYMENT_HTTP_500").value(true));

    mockMvc
        .perform(
            post("/api/payments")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"orderId\":\"%s\",\"paymentMethod\":\"CARD\"}".formatted(orderId)))
        .andExpect(status().isInternalServerError())
        .andExpect(jsonPath("$.status").value(500));

    mockMvc.perform(post("/api/demo/scenarios/reset")).andExpect(status().isOk());

    mockMvc
        .perform(
            post("/api/payments")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"orderId\":\"%s\",\"paymentMethod\":\"CARD\"}".formatted(orderId)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("PAID"));
  }

  @Test
  void elevatedPaymentFailureRateSlowCheckoutAndRefundFailureScenarios() throws Exception {
    mockMvc
        .perform(post("/api/demo/scenarios/SLOW_CHECKOUT/activate"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.SLOW_CHECKOUT").value(true));

    String orderId = checkout(createCart("prod-3", 1));

    mockMvc
        .perform(post("/api/demo/scenarios/ELEVATED_PAYMENT_FAILURE_RATE/activate"))
        .andExpect(status().isOk());

    // Deterministic 2/3 failure rate: 1st fails (502), 2nd fails (502), 3rd succeeds (200)
    mockMvc
        .perform(
            post("/api/payments")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"orderId\":\"%s\",\"paymentMethod\":\"CARD\"}".formatted(orderId)))
        .andExpect(status().isBadGateway());

    mockMvc
        .perform(
            post("/api/payments")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"orderId\":\"%s\",\"paymentMethod\":\"CARD\"}".formatted(orderId)))
        .andExpect(status().isBadGateway());

    mockMvc
        .perform(
            post("/api/payments")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"orderId\":\"%s\",\"paymentMethod\":\"CARD\"}".formatted(orderId)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("PAID"));

    mockMvc
        .perform(post("/api/demo/scenarios/REFUND_FAILURE/activate"))
        .andExpect(status().isOk());

    mockMvc
        .perform(
            post("/api/refunds")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"orderId\":\"%s\",\"reason\":\"Defective\"}".formatted(orderId)))
        .andExpect(status().isInternalServerError())
        .andExpect(jsonPath("$.status").value(500));

    // Verify slow checkout WARN and ERROR logs were recorded
    logBuffer.flush();
    @SuppressWarnings("unchecked")
    ArgumentCaptor<List<TracebackLogEntry>> captor = ArgumentCaptor.forClass(List.class);
    verify(logClient, atLeastOnce()).sendBatch(captor.capture());
    List<TracebackLogEntry> allLogs =
        captor.getAllValues().stream().flatMap(List::stream).toList();
    assertThat(allLogs).anyMatch(e -> "WARN".equals(e.level()) && e.message().contains("Slow checkout"));
    assertThat(allLogs).anyMatch(e -> "ERROR".equals(e.level()) && e.httpStatus() == 502);
    assertThat(allLogs).anyMatch(e -> "ERROR".equals(e.level()) && e.message().contains("Refund"));
  }

  @Test
  void coreShoppingContinuesWhenLogIngestionFails() throws Exception {
    when(logClient.sendBatch(anyList())).thenReturn(false);

    String cartId = createCart("prod-4", 1);
    String orderId = checkout(cartId);

    mockMvc
        .perform(
            post("/api/payments")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"orderId\":\"%s\",\"paymentMethod\":\"CARD\"}".formatted(orderId)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("PAID"));

    int drained = logBuffer.flush();
    assertThat(drained).isGreaterThan(0);
    assertThat(scenarioStateService.isActive(FailureScenario.PAYMENT_HTTP_500)).isFalse();
  }

  @Test
  void invalidRequestsReturn400() throws Exception {
    mockMvc
        .perform(
            post("/api/cart")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"productId\":\"\",\"quantity\":0}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.status").value(400));
  }

  private String createCart(String productId, int quantity) throws Exception {
    MvcResult result =
        mockMvc
            .perform(
                post("/api/cart")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(
                        "{\"productId\":\"%s\",\"quantity\":%d}".formatted(productId, quantity)))
            .andExpect(status().isOk())
            .andReturn();
    JsonNode node = objectMapper.readTree(result.getResponse().getContentAsString());
    return node.get("cartId").asString();
  }

  private String checkout(String cartId) throws Exception {
    MvcResult result =
        mockMvc
            .perform(
                post("/api/checkout")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"cartId\":\"%s\"}".formatted(cartId)))
            .andExpect(status().isOk())
            .andReturn();
    JsonNode node = objectMapper.readTree(result.getResponse().getContentAsString());
    return node.get("orderId").asString();
  }
}
