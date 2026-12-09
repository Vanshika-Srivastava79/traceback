package com.traceback.tracebackapi.parse;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

/**
 * Deterministically normalizes dynamic log values into templates and computes service-scoped
 * SHA-256 fingerprints for grouping.
 */
@Component
public class LogTemplateBuilder {

  // Ordered from most-specific to least-specific so composite tokens are not partially replaced.
  private static final Pattern UUID_PATTERN =
      Pattern.compile(
          "\\b[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}\\b");

  private static final Pattern ISO_TIMESTAMP_PATTERN =
      Pattern.compile(
          "\\b\\d{4}-\\d{2}-\\d{2}[T ]\\d{2}:\\d{2}:\\d{2}(?:\\.\\d+)?(?:Z|[+-]\\d{2}:\\d{2})?\\b");

  private static final Pattern IPV4_PATTERN =
      Pattern.compile("\\b(?:\\d{1,3}\\.){3}\\d{1,3}(?::\\d{1,5})?\\b");

  private static final Pattern LONG_HEX_PATTERN = Pattern.compile("\\b[0-9a-fA-F]{16,}\\b");

  // Normalize numbers while preserving alphanumeric identifiers (v2, sha256) and HTTP status codes.
  private static final Pattern NUMBER_PATTERN =
      Pattern.compile(
          "(?<![a-zA-Z0-9_])(?<!(?i)http )(?<!(?i)status=)(?<!(?i)status:)(?<!(?i)status )-?\\d+(?:\\.\\d+)?");

  private static final Pattern WHITESPACE_PATTERN = Pattern.compile("\\s+");
  private static final HexFormat HEX = HexFormat.of();

  /** Returns a normalized template string without modifying the caller's input. */
  public String buildTemplate(String message) {
    if (message == null || message.isBlank()) {
      return "";
    }
    String normalized = UUID_PATTERN.matcher(message).replaceAll("<UUID>");
    normalized = ISO_TIMESTAMP_PATTERN.matcher(normalized).replaceAll("<TS>");
    normalized = IPV4_PATTERN.matcher(normalized).replaceAll("<IP>");
    normalized = LONG_HEX_PATTERN.matcher(normalized).replaceAll("<HEX>");
    normalized = NUMBER_PATTERN.matcher(normalized).replaceAll("<NUM>");
    return WHITESPACE_PATTERN.matcher(normalized).replaceAll(" ").trim();
  }

  /** Computes a 64-char SHA-256 hex fingerprint from {@code service + "\n" + template}. */
  public String fingerprint(String service, String message) {
    if (service == null || service.isBlank()) {
      throw new IllegalArgumentException("service must not be blank");
    }
    String template = buildTemplate(message);
    String input = service + "\n" + template;
    try {
      MessageDigest digest = MessageDigest.getInstance("SHA-256");
      return HEX.formatHex(digest.digest(input.getBytes(StandardCharsets.UTF_8)));
    } catch (NoSuchAlgorithmException ex) {
      throw new IllegalStateException("SHA-256 algorithm not available", ex);
    }
  }
}
