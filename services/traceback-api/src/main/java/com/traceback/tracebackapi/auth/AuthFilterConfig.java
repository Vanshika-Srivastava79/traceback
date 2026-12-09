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

  @Bean
  public FilterRegistrationBean<DashboardBasicAuthFilter> dashboardBasicAuthFilterRegistration(
      @Value("${traceback.dashboard.admin-user:}") String adminUser,
      @Value("${traceback.dashboard.admin-password:}") String adminPassword) {
    FilterRegistrationBean<DashboardBasicAuthFilter> registration = new FilterRegistrationBean<>();
    registration.setFilter(new DashboardBasicAuthFilter(adminUser, adminPassword));
    registration.addUrlPatterns("/api/v1/incidents", "/api/v1/incidents/*");
    registration.setOrder(Ordered.HIGHEST_PRECEDENCE + 11);
    return registration;
  }

  @Bean
  public FilterRegistrationBean<InternalTokenAuthFilter> internalTokenAuthFilterRegistration(
      @Value("${traceback.internal.api-token:}") String internalApiToken) {
    FilterRegistrationBean<InternalTokenAuthFilter> registration = new FilterRegistrationBean<>();
    registration.setFilter(new InternalTokenAuthFilter(internalApiToken));
    registration.addUrlPatterns("/internal/v1/*");
    registration.setOrder(Ordered.HIGHEST_PRECEDENCE + 12);
    return registration;
  }
}
