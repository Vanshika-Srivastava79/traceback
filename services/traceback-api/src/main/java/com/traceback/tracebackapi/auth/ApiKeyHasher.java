package com.traceback.tracebackapi.auth;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import org.springframework.stereotype.Component;

/** Hashes raw API keys using SHA-256 so plaintext keys are never stored or logged. */
@Component
public class ApiKeyHasher {

  private static final HexFormat HEX = HexFormat.of();

  /** Returns the 64-character lowercase hex SHA-256 digest of {@code rawKey}. */
  public String sha256Hex(String rawKey) {
    if (rawKey == null || rawKey.isBlank()) {
      throw new IllegalArgumentException("API key must not be blank");
    }
    try {
      MessageDigest digest = MessageDigest.getInstance("SHA-256");
      byte[] hash = digest.digest(rawKey.getBytes(StandardCharsets.UTF_8));
      return HEX.formatHex(hash);
    } catch (NoSuchAlgorithmException ex) {
      throw new IllegalStateException("SHA-256 algorithm not available", ex);
    }
  }
}
