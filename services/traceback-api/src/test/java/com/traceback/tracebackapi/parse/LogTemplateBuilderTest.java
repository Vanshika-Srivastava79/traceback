package com.traceback.tracebackapi.parse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class LogTemplateBuilderTest {

  private final LogTemplateBuilder builder = new LogTemplateBuilder();

  @Test
  void normalizesDynamicValuesInOrder() {
    String message =
        "2026-12-09T10:15:30.123Z Request 550e8400-e29b-41d4-a716-446655440000 "
            + "from 192.168.1.42:8080 trace 0123456789abcdef0123 failed after 5000ms";

    String template = builder.buildTemplate(message);

    assertThat(template)
        .isEqualTo(
            "<TS> Request <UUID> from <IP> trace <HEX> failed after <NUM>ms");
  }

  @Test
  void preservesSemanticHttpStatusCodesAndAlphanumericIdentifiers() {
    String template = builder.buildTemplate("v2 gateway returned HTTP 504 status=504");

    assertThat(template).isEqualTo("v2 gateway returned HTTP 504 status=504");
  }

  @Test
  void producesSameFingerprintForSamePatternWithDifferentVariables() {
    String h1 = builder.fingerprint("payment-service", "Timeout after 1200ms for order 101");
    String h2 = builder.fingerprint("payment-service", "Timeout after 5400ms for order 999");

    assertThat(h1).hasSize(64).isEqualTo(h2);
  }

  @Test
  void producesDifferentFingerprintsForUnrelatedMessages() {
    String h1 = builder.fingerprint("payment-service", "Timeout after 5000ms");
    String h2 = builder.fingerprint("payment-service", "Connection refused on port 5432");

    assertThat(h1).isNotEqualTo(h2);
  }

  @Test
  void isolatesFingerprintsByService() {
    String h1 = builder.fingerprint("payment-service", "Connection refused");
    String h2 = builder.fingerprint("order-service", "Connection refused");

    assertThat(h1).isNotEqualTo(h2);
  }

  @Test
  void handlesWhitespaceNullAndBlankInputsSafely() {
    assertThat(builder.buildTemplate(null)).isEmpty();
    assertThat(builder.buildTemplate("   \t\n  ")).isEmpty();
    assertThat(builder.buildTemplate("  DB   pool\texhausted  ")).isEqualTo("DB pool exhausted");
    assertThat(builder.fingerprint("demo-shop", null)).hasSize(64);
    assertThatThrownBy(() -> builder.fingerprint(" ", "ok"))
        .isInstanceOf(IllegalArgumentException.class);
  }
}
