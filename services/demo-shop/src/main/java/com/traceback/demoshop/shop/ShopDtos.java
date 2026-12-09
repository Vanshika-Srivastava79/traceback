package com.traceback.demoshop.shop;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.Map;

/** Request and response DTOs for the Demo Shop API. */
public final class ShopDtos {

  private ShopDtos() {}

  public record CartRequest(
      String cartId,
      @NotBlank(message = "productId is required") String productId,
      @Min(value = 1, message = "quantity must be at least 1")
          @Max(value = 50, message = "quantity must be 50 or fewer")
          int quantity) {}

  public record CartResponse(String cartId, Map<String, Integer> items, BigDecimal totalAmount) {}

  public record CheckoutRequest(@NotBlank(message = "cartId is required") String cartId) {}

  public record CheckoutResponse(
      String orderId, String cartId, String status, BigDecimal totalAmount) {}

  public record PaymentRequest(
      @NotBlank(message = "orderId is required") String orderId,
      @NotBlank(message = "paymentMethod is required")
          @Size(max = 32, message = "paymentMethod must be 32 characters or fewer")
          String paymentMethod) {}

  public record PaymentResponse(
      String paymentId, String orderId, String status, BigDecimal amount) {}

  public record RefundRequest(
      @NotBlank(message = "orderId is required") String orderId,
      @NotBlank(message = "reason is required")
          @Size(max = 200, message = "reason must be 200 characters or fewer")
          String reason) {}

  public record RefundResponse(
      String refundId, String orderId, String status, BigDecimal amount) {}

  public record HealthResponse(String status, String service, String version) {}
}
