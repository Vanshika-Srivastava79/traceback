package com.traceback.tracebackapi.auth;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;

/** Registers {@link ApiKeyAuthFilter} only for log ingestion endpoints. */
@Configuration
public class AuthFilterConfig {

  @Bean
  public FilterRegistrationBean<ApiKeyAuthFilter> apiKeyAuthFilterRegistration(
      ApiKeyRepository apiKeyRepository,
      ApiKeyHasher apiKeyHasher,
      @Value("${traceback.auth.rate-limit-per-minute:60}") int maxRequestsPerMinute) {
    FilterRegistrationBean<ApiKeyAuthFilter> registration = new FilterRegistrationBean<>();
    registration.setFilter(
        new ApiKeyAuthFilter(apiKeyRepository, apiKeyHasher, maxRequestsPerMinute));
    registration.addUrlPatterns("/api/v1/logs");
    registration.setOrder(Ordered.HIGHEST_PRECEDENCE + 10);
    return registration;
  }
}
