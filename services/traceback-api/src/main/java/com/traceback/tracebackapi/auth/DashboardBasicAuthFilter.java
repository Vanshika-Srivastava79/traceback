package com.traceback.tracebackapi.auth;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Base64;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.web.filter.OncePerRequestFilter;

/** Protects dashboard incident endpoints with HTTP Basic authentication. */
public class DashboardBasicAuthFilter extends OncePerRequestFilter {

  private static final String BASIC_PREFIX = "Basic ";

  private final byte[] expectedUserBytes;
  private final byte[] expectedPasswordBytes;
  private final boolean configured;

  public DashboardBasicAuthFilter(String adminUser, String adminPassword) {
    this.configured =
        adminUser != null && !adminUser.isBlank() && adminPassword != null && !adminPassword.isBlank();
    this.expectedUserBytes =
        adminUser != null ? adminUser.getBytes(StandardCharsets.UTF_8) : new byte[0];
    this.expectedPasswordBytes =
        adminPassword != null ? adminPassword.getBytes(StandardCharsets.UTF_8) : new byte[0];
  }

  @Override
  protected boolean shouldNotFilter(HttpServletRequest request) {
    String uri = request.getRequestURI();
    return !("/api/v1/incidents".equals(uri) || uri.startsWith("/api/v1/incidents/"));
  }

  @Override
  protected void doFilterInternal(
      HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
      throws ServletException, IOException {
    if (!configured || !isAuthorized(request.getHeader(HttpHeaders.AUTHORIZATION))) {
      writeUnauthorized(response);
      return;
    }
    filterChain.doFilter(request, response);
  }

  private boolean isAuthorized(String authHeader) {
    if (authHeader == null || !authHeader.regionMatches(true, 0, BASIC_PREFIX, 0, BASIC_PREFIX.length())) {
      return false;
    }
    String encoded = authHeader.substring(BASIC_PREFIX.length()).trim();
    if (encoded.isEmpty()) {
      return false;
    }

    byte[] decodedBytes;
    try {
      decodedBytes = Base64.getDecoder().decode(encoded);
    } catch (IllegalArgumentException ex) {
      return false;
    }

    String decoded = new String(decodedBytes, StandardCharsets.UTF_8);
    int colonIndex = decoded.indexOf(':');
    if (colonIndex <= 0) {
      return false;
    }

    byte[] suppliedUser = decoded.substring(0, colonIndex).getBytes(StandardCharsets.UTF_8);
    byte[] suppliedPassword = decoded.substring(colonIndex + 1).getBytes(StandardCharsets.UTF_8);

    boolean userMatch = MessageDigest.isEqual(expectedUserBytes, suppliedUser);
    boolean passwordMatch = MessageDigest.isEqual(expectedPasswordBytes, suppliedPassword);
    return userMatch & passwordMatch;
  }

  private void writeUnauthorized(HttpServletResponse response) throws IOException {
    response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
    response.setHeader(HttpHeaders.WWW_AUTHENTICATE, "Basic realm=\"TraceBack\"");
    response.setCharacterEncoding(StandardCharsets.UTF_8.name());
    response.setContentType(MediaType.APPLICATION_JSON_VALUE);
    String body =
        String.format(
            "{\"status\":401,\"error\":\"Unauthorized\",\"message\":\"Invalid or missing credentials\",\"details\":[],\"timestamp\":\"%s\"}",
            Instant.now());
    response.getWriter().write(body);
  }
}
