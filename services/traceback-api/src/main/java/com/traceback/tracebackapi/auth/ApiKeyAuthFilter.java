package com.traceback.tracebackapi.auth;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.http.MediaType;
import org.springframework.web.filter.OncePerRequestFilter;

/** Authenticates {@code X-API-Key} requests and enforces a per-key rate limit. */
public class ApiKeyAuthFilter extends OncePerRequestFilter {

  private static final String HEADER_NAME = "X-API-Key";
  private static final long WINDOW_MILLIS = 60_000L;

  private final ApiKeyRepository apiKeyRepository;
  private final ApiKeyHasher apiKeyHasher;
  private final int maxRequestsPerMinute;
  private final ConcurrentHashMap<UUID, WindowCounter> rateWindows = new ConcurrentHashMap<>();

  public ApiKeyAuthFilter(
      ApiKeyRepository apiKeyRepository, ApiKeyHasher apiKeyHasher, int maxRequestsPerMinute) {
    this.apiKeyRepository = apiKeyRepository;
    this.apiKeyHasher = apiKeyHasher;
    this.maxRequestsPerMinute = maxRequestsPerMinute;
  }

  @Override
  protected boolean shouldNotFilter(HttpServletRequest request) {
    return !("POST".equalsIgnoreCase(request.getMethod())
        && "/api/v1/logs".equals(request.getRequestURI()));
  }

  @Override
  protected void doFilterInternal(
      HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
      throws ServletException, IOException {
    String rawKey = request.getHeader(HEADER_NAME);
    if (rawKey == null || rawKey.isBlank()) {
      writeError(response, 401, "Unauthorized", "Invalid or missing API key");
      return;
    }

    String keyHash = apiKeyHasher.sha256Hex(rawKey);
    Optional<ApiKey> activeKey = apiKeyRepository.findByKeyHashAndRevokedFalse(keyHash);
    if (activeKey.isEmpty()) {
      writeError(response, 401, "Unauthorized", "Invalid or missing API key");
      return;
    }

    if (isRateLimited(activeKey.get().getId())) {
      writeError(response, 429, "Too Many Requests", "Rate limit exceeded");
      return;
    }

    filterChain.doFilter(request, response);
  }

  private boolean isRateLimited(UUID keyId) {
    long now = System.currentTimeMillis();
    WindowCounter counter = rateWindows.computeIfAbsent(keyId, k -> new WindowCounter(now));
    return counter.incrementAndCheckExceeded(now, maxRequestsPerMinute);
  }

  private void writeError(HttpServletResponse response, int status, String error, String message)
      throws IOException {
    response.setStatus(status);
    response.setCharacterEncoding(StandardCharsets.UTF_8.name());
    response.setContentType(MediaType.APPLICATION_JSON_VALUE);
    String body =
        String.format(
            "{\"status\":%d,\"error\":\"%s\",\"message\":\"%s\",\"details\":[],\"timestamp\":\"%s\"}",
            status, error, message, Instant.now());
    response.getWriter().write(body);
  }

  private static final class WindowCounter {
    private long windowStartMillis;
    private int count;

    private WindowCounter(long windowStartMillis) {
      this.windowStartMillis = windowStartMillis;
    }

    private synchronized boolean incrementAndCheckExceeded(long now, int limit) {
      if (now - windowStartMillis >= WINDOW_MILLIS) {
        windowStartMillis = now;
        count = 0;
      }
      count++;
      return count > limit;
    }
  }
}
