package com.traceback.demoshop.shop;

import com.traceback.demoshop.demo.FailureScenario;
import com.traceback.demoshop.demo.ScenarioStateService;
import com.traceback.demoshop.logging.TracebackLogBuffer;
import com.traceback.demoshop.shop.ShopDtos.CartRequest;
import com.traceback.demoshop.shop.ShopDtos.CartResponse;
import com.traceback.demoshop.shop.ShopDtos.CheckoutRequest;
import com.traceback.demoshop.shop.ShopDtos.CheckoutResponse;
import com.traceback.demoshop.shop.ShopDtos.PaymentRequest;
import com.traceback.demoshop.shop.ShopDtos.PaymentResponse;
import com.traceback.demoshop.shop.ShopDtos.RefundRequest;
import com.traceback.demoshop.shop.ShopDtos.RefundResponse;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * In-memory Demo Shop service that executes shopping flows, applies controlled failure scenarios,
 * and emits structured logs to {@link TracebackLogBuffer}.
 */
@Service
public class ShopService {

  private static final List<Product> CATALOG =
      List.of(
          new Product(
              "prod-1", "Mechanical Keyboard", "Peripherals", new BigDecimal("89.99"), 25),
          new Product("prod-2", "USB-C Dock", "Accessories", new BigDecimal("54.50"), 40),
          new Product("prod-3", "27-inch Monitor", "Displays", new BigDecimal("249.00"), 12),
          new Product("prod-4", "Ergonomic Mouse", "Peripherals", new BigDecimal("42.00"), 35),
          new Product("prod-5", "Laptop Stand", "Accessories", new BigDecimal("29.99"), 50));

  private final Map<String, Product> catalogById = new ConcurrentHashMap<>();
  private final Map<String, Map<String, Integer>> carts = new ConcurrentHashMap<>();
  private final Map<String, OrderRecord> orders = new ConcurrentHashMap<>();

  private final ScenarioStateService scenarioStateService;
  private final TracebackLogBuffer logBuffer;
  private final long slowCheckoutDelayMs;

  public ShopService(
      ScenarioStateService scenarioStateService,
      TracebackLogBuffer logBuffer,
      @Value("${demo.shop.slow-checkout-delay-ms:1200}") long slowCheckoutDelayMs) {
    this.scenarioStateService = scenarioStateService;
    this.logBuffer = logBuffer;
    this.slowCheckoutDelayMs = Math.max(0, slowCheckoutDelayMs);
    for (Product product : CATALOG) {
      catalogById.put(product.id(), product);
    }
  }

  public List<Product> listProducts() {
    long start = System.nanoTime();
    String traceId = UUID.randomUUID().toString();
    long durationMs = elapsedMs(start);
    logBuffer.record(
        "INFO",
        "Listed product catalog count=" + CATALOG.size(),
        200,
        durationMs,
        traceId);
    return CATALOG;
  }

  public CartResponse addToCart(CartRequest request) {
    long start = System.nanoTime();
    String traceId = UUID.randomUUID().toString();
    Product product = catalogById.get(request.productId());
    if (product == null) {
      logBuffer.record(
          "WARN",
          "Cart update rejected unknown productId=" + request.productId(),
          404,
          elapsedMs(start),
          traceId);
      throw new ShopServiceException(404, "Product not found");
    }

    String cartId =
        (request.cartId() == null || request.cartId().isBlank())
            ? "cart-" + UUID.randomUUID()
            : request.cartId();

    Map<String, Integer> items =
        carts.computeIfAbsent(cartId, ignored -> new ConcurrentHashMap<>());
    items.merge(product.id(), request.quantity(), Integer::sum);

    BigDecimal total = calculateCartTotal(items);
    logBuffer.record(
        "INFO",
        "Added item to cartId=" + cartId + " productId=" + product.id() + " qty=" + request.quantity(),
        200,
        elapsedMs(start),
        traceId);
    return new CartResponse(cartId, Map.copyOf(items), total);
  }

  public CheckoutResponse checkout(CheckoutRequest request) {
    long start = System.nanoTime();
    String traceId = UUID.randomUUID().toString();
    Map<String, Integer> items = carts.get(request.cartId());
    if (items == null || items.isEmpty()) {
      logBuffer.record(
          "WARN",
          "Checkout rejected empty or missing cartId=" + request.cartId(),
          404,
          elapsedMs(start),
          traceId);
      throw new ShopServiceException(404, "Cart not found or empty");
    }

    boolean slowCheckout = scenarioStateService.isActive(FailureScenario.SLOW_CHECKOUT);
    if (slowCheckout && slowCheckoutDelayMs > 0) {
      sleepQuietly(slowCheckoutDelayMs);
    }

    String orderId = "ord-" + UUID.randomUUID();
    BigDecimal total = calculateCartTotal(items);
    orders.put(orderId, new OrderRecord(orderId, request.cartId(), total, "PENDING_PAYMENT"));
    carts.remove(request.cartId());

    long durationMs = elapsedMs(start);
    if (slowCheckout) {
      long reportedDuration = Math.max(durationMs, 1200L);
      logBuffer.record(
          "WARN",
          "Slow checkout detected orderId=" + orderId + " cartId=" + request.cartId(),
          200,
          reportedDuration,
          traceId);
    } else {
      logBuffer.record(
          "INFO",
          "Checkout completed orderId=" + orderId + " total=" + total,
          200,
          durationMs,
          traceId);
    }
    return new CheckoutResponse(orderId, request.cartId(), "PENDING_PAYMENT", total);
  }

  public PaymentResponse processPayment(PaymentRequest request) {
    long start = System.nanoTime();
    String traceId = UUID.randomUUID().toString();
    OrderRecord order = orders.get(request.orderId());
    if (order == null) {
      logBuffer.record(
          "WARN",
          "Payment rejected unknown orderId=" + request.orderId(),
          404,
          elapsedMs(start),
          traceId);
      throw new ShopServiceException(404, "Order not found");
    }

    if (scenarioStateService.isActive(FailureScenario.PAYMENT_GATEWAY_TIMEOUT)) {
      logBuffer.record(
          "ERROR",
          "Payment gateway timeout after 3000ms orderId="
              + order.orderId()
              + " method="
              + request.paymentMethod(),
          504,
          Math.max(elapsedMs(start), 3000L),
          traceId);
      throw new ShopServiceException(504, "Payment gateway timed out");
    }

    if (scenarioStateService.isActive(FailureScenario.PAYMENT_HTTP_500)) {
      logBuffer.record(
          "ERROR",
          "Payment processor returned HTTP 500 Internal Server Error orderId=" + order.orderId(),
          500,
          elapsedMs(start),
          traceId);
      throw new ShopServiceException(500, "Payment processing failed");
    }

    if (scenarioStateService.shouldFailElevatedPayment()) {
      logBuffer.record(
          "ERROR",
          "Payment declined by upstream gateway orderId="
              + order.orderId()
              + " method="
              + request.paymentMethod(),
          502,
          elapsedMs(start),
          traceId);
      throw new ShopServiceException(502, "Payment declined by upstream gateway");
    }

    orders.put(
        order.orderId(),
        new OrderRecord(order.orderId(), order.cartId(), order.totalAmount(), "PAID"));
    String paymentId = "pay-" + UUID.randomUUID();
    logBuffer.record(
        "INFO",
        "Payment succeeded paymentId=" + paymentId + " orderId=" + order.orderId(),
        200,
        elapsedMs(start),
        traceId);
    return new PaymentResponse(paymentId, order.orderId(), "PAID", order.totalAmount());
  }

  public RefundResponse processRefund(RefundRequest request) {
    long start = System.nanoTime();
    String traceId = UUID.randomUUID().toString();
    OrderRecord order = orders.get(request.orderId());
    if (order == null) {
      logBuffer.record(
          "WARN",
          "Refund rejected unknown orderId=" + request.orderId(),
          404,
          elapsedMs(start),
          traceId);
      throw new ShopServiceException(404, "Order not found");
    }

    if (scenarioStateService.isActive(FailureScenario.REFUND_FAILURE)) {
      logBuffer.record(
          "ERROR",
          "Refund processing failed for orderId="
              + order.orderId()
              + " reason=ledger_reconciliation_error",
          500,
          elapsedMs(start),
          traceId);
      throw new ShopServiceException(500, "Refund processing failed");
    }

    orders.put(
        order.orderId(),
        new OrderRecord(order.orderId(), order.cartId(), order.totalAmount(), "REFUNDED"));
    String refundId = "ref-" + UUID.randomUUID();
    logBuffer.record(
        "INFO",
        "Refund completed refundId=" + refundId + " orderId=" + order.orderId(),
        200,
        elapsedMs(start),
        traceId);
    return new RefundResponse(refundId, order.orderId(), "REFUNDED", order.totalAmount());
  }

  private BigDecimal calculateCartTotal(Map<String, Integer> items) {
    BigDecimal total = BigDecimal.ZERO;
    for (Map.Entry<String, Integer> entry : items.entrySet()) {
      Product product = catalogById.get(entry.getKey());
      if (product != null) {
        total = total.add(product.price().multiply(BigDecimal.valueOf(entry.getValue())));
      }
    }
    return total;
  }

  private static long elapsedMs(long startNano) {
    return Math.max(1L, (System.nanoTime() - startNano) / 1_000_000L);
  }

  private static void sleepQuietly(long millis) {
    try {
      Thread.sleep(millis);
    } catch (InterruptedException ex) {
      Thread.currentThread().interrupt();
    }
  }

  private record OrderRecord(
      String orderId, String cartId, BigDecimal totalAmount, String status) {}
}
