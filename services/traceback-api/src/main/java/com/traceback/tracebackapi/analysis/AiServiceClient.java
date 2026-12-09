package com.traceback.tracebackapi.analysis;

import com.traceback.tracebackapi.analysis.IncidentAnalysis.ConfidenceLevel;
import com.traceback.tracebackapi.analysis.dto.InvestigationResponse.EvidenceRef;
import java.net.SocketTimeoutException;
import java.net.http.HttpClient;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

/** HTTP client calling the Python FastAPI {@code /investigate} endpoint using {@link RestClient}. */
@Component
public class AiServiceClient {

  private static final String SERVICE_TOKEN_HEADER = "X-AI-Service-Token";

  private final RestClient restClient;
  private final String serviceToken;

  @Autowired
  public AiServiceClient(
      @Value("${traceback.ai.service-url:http://localhost:8000}") String serviceUrl,
      @Value("${traceback.ai.service-token:}") String serviceToken,
      @Value("${traceback.ai.connect-timeout-ms:5000}") long connectTimeoutMs,
      @Value("${traceback.ai.read-timeout-ms:25000}") long readTimeoutMs) {
    HttpClient httpClient =
        HttpClient.newBuilder().connectTimeout(Duration.ofMillis(connectTimeoutMs)).build();
    JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
    requestFactory.setReadTimeout(Duration.ofMillis(readTimeoutMs));
    this.restClient =
        RestClient.builder().baseUrl(serviceUrl).requestFactory(requestFactory).build();
    this.serviceToken = serviceToken;
  }

  AiServiceClient(RestClient restClient, String serviceToken) {
    this.restClient = restClient;
    this.serviceToken = serviceToken;
  }

  /** Requests a single AI investigation for {@code incidentId}. */
  public AiInvestigationResult investigate(UUID incidentId) {
    if (serviceToken == null || serviceToken.isBlank()) {
      throw new AiServiceException(503, "AI service is not configured");
    }

    AiInvestigationResult result;
    try {
      result =
          restClient
              .post()
              .uri("/investigate")
              .header(SERVICE_TOKEN_HEADER, serviceToken)
              .contentType(MediaType.APPLICATION_JSON)
              .body(Map.of("incidentId", incidentId.toString()))
              .retrieve()
              .body(AiInvestigationResult.class);
    } catch (RestClientResponseException ex) {
      int code = ex.getStatusCode().value();
      if (code == 503 || code == 504) {
        throw new AiServiceException(
            code, code == 504 ? "AI investigation timed out" : "AI service unavailable");
      }
      throw new AiServiceException(502, "AI service failed to investigate incident");
    } catch (ResourceAccessException ex) {
      if (isTimeout(ex)) {
        throw new AiServiceException(504, "AI investigation timed out");
      }
      throw new AiServiceException(503, "AI service unavailable");
    } catch (RestClientException ex) {
      throw new AiServiceException(502, "AI service returned an invalid response");
    }

    if (!isValidResult(result)) {
      throw new AiServiceException(502, "AI service returned an invalid response");
    }
    return result;
  }

  private boolean isValidResult(AiInvestigationResult result) {
    return result != null
        && result.cause() != null
        && !result.cause().isBlank()
        && result.explanation() != null
        && !result.explanation().isBlank()
        && result.fix() != null
        && !result.fix().isBlank()
        && result.confidence() != null
        && result.model() != null
        && !result.model().isBlank()
        && result.evidence() != null;
  }

  private boolean isTimeout(Throwable ex) {
    Throwable current = ex;
    while (current != null) {
      if (current instanceof SocketTimeoutException || current instanceof HttpTimeoutException) {
        return true;
      }
      current = current.getCause();
    }
    return false;
  }

  /** Payload returned by Python {@code POST /investigate}. */
  public record AiInvestigationResult(
      UUID incidentId,
      String cause,
      String explanation,
      List<EvidenceRef> evidence,
      String fix,
      ConfidenceLevel confidence,
      boolean unsure,
      String model) {}

  /** Safe exception carrying an HTTP status without leaking credentials or raw upstream errors. */
  public static class AiServiceException extends RuntimeException {
    private final int statusCode;

    public AiServiceException(int statusCode, String message) {
      super(message);
      this.statusCode = statusCode;
    }

    public int getStatusCode() {
      return statusCode;
    }
  }
}
