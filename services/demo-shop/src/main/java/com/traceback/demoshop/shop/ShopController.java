package com.traceback.demoshop.shop;

import com.traceback.demoshop.shop.ShopDtos.CartRequest;
import com.traceback.demoshop.shop.ShopDtos.CartResponse;
import com.traceback.demoshop.shop.ShopDtos.CheckoutRequest;
import com.traceback.demoshop.shop.ShopDtos.CheckoutResponse;
import com.traceback.demoshop.shop.ShopDtos.HealthResponse;
import com.traceback.demoshop.shop.ShopDtos.PaymentRequest;
import com.traceback.demoshop.shop.ShopDtos.PaymentResponse;
import com.traceback.demoshop.shop.ShopDtos.RefundRequest;
import com.traceback.demoshop.shop.ShopDtos.RefundResponse;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** REST controller exposing the Demo Shop shopping endpoints and {@code GET /health}. */
@RestController
public class ShopController {

  private final ShopService shopService;
  private final String serviceName;
  private final String version;

  public ShopController(
      ShopService shopService,
      @Value("${traceback.ingest.service-name:demo-shop}") String serviceName,
      @Value("${traceback.ingest.version:1.0.0}") String version) {
    this.shopService = shopService;
    this.serviceName = serviceName;
    this.version = version;
  }

  @GetMapping("/api/products")
  public List<Product> listProducts() {
    return shopService.listProducts();
  }

  @PostMapping("/api/cart")
  public CartResponse addToCart(@Valid @RequestBody CartRequest request) {
    return shopService.addToCart(request);
  }

  @PostMapping("/api/checkout")
  public CheckoutResponse checkout(@Valid @RequestBody CheckoutRequest request) {
    return shopService.checkout(request);
  }

  @PostMapping("/api/payments")
  public PaymentResponse processPayment(@Valid @RequestBody PaymentRequest request) {
    return shopService.processPayment(request);
  }

  @PostMapping("/api/refunds")
  public RefundResponse processRefund(@Valid @RequestBody RefundRequest request) {
    return shopService.processRefund(request);
  }

  @GetMapping("/health")
  public HealthResponse health() {
    return new HealthResponse("UP", serviceName, version);
  }
}
