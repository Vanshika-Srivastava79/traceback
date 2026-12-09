package com.traceback.tracebackapi.auth;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import org.springframework.http.MediaType;
import org.springframework.web.filter.OncePerRequestFilter;

/** Protects {@code /internal/v1/**} endpoints using the {@code X-Internal-Token} header. */
public class InternalTokenAuthFilter extends OncePerRequestFilter {

  private static final String HEADER_NAME = "X-Internal-Token";

  private final byte[] expectedTokenBytes;
  private final boolean configured;

  public InternalTokenAuthFilter(String expectedToken) {
    this.configured = expectedToken != null && !expectedToken.isBlank();
    this.expectedTokenBytes =
        expectedToken != null ? expectedToken.getBytes(StandardCharsets.UTF_8) : new byte[0];
  }

  @Override
  protected boolean shouldNotFilter(HttpServletRequest request) {
    return !request.getRequestURI().startsWith("/internal/v1/");
  }

  @Override
  protected void doFilterInternal(
      HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
      throws ServletException, IOException {
    String supplied = request.getHeader(HEADER_NAME);
    if (!configured
        || supplied == null
        || supplied.isBlank()
        || !MessageDigest.isEqual(
            expectedTokenBytes, supplied.getBytes(StandardCharsets.UTF_8))) {
      writeUnauthorized(response);
      return;
    }
    filterChain.doFilter(request, response);
  }

  private void writeUnauthorized(HttpServletResponse response) throws IOException {
    response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
    response.setCharacterEncoding(StandardCharsets.UTF_8.name());
    response.setContentType(MediaType.APPLICATION_JSON_VALUE);
    String body =
        String.format(
            "{\"status\":401,\"error\":\"Unauthorized\",\"message\":\"Invalid or missing internal token\",\"details\":[],\"timestamp\":\"%s\"}",
            Instant.now());
    response.getWriter().write(body);
  }
}
