package com.traceback.tracebackapi.web;

import com.traceback.tracebackapi.analysis.AiServiceClient.AiServiceException;
import com.traceback.tracebackapi.incident.IncidentService.IncidentNotFoundException;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Type;
import java.util.List;
import org.springframework.core.MethodParameter;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpInputMessage;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.servlet.mvc.method.annotation.RequestBodyAdviceAdapter;

/** Global error handler and 1 MB request body guard for REST endpoints. */
@RestControllerAdvice
public class GlobalExceptionHandler extends RequestBodyAdviceAdapter {

  private static final long MAX_BODY_BYTES = 1_048_576L;

  @Override
  public boolean supports(
      MethodParameter methodParameter,
      Type targetType,
      Class<? extends HttpMessageConverter<?>> converterType) {
    return true;
  }

  @Override
  public HttpInputMessage beforeBodyRead(
      HttpInputMessage inputMessage,
      MethodParameter parameter,
      Type targetType,
      Class<? extends HttpMessageConverter<?>> converterType)
      throws IOException {
    long contentLength = inputMessage.getHeaders().getContentLength();
    if (contentLength > MAX_BODY_BYTES) {
      throw new MaxUploadSizeExceededException(MAX_BODY_BYTES);
    }
    return new BoundedHttpInputMessage(inputMessage, MAX_BODY_BYTES);
  }

  @ExceptionHandler(MethodArgumentNotValidException.class)
  public ResponseEntity<ApiErrorResponse> handleValidation(MethodArgumentNotValidException ex) {
    List<String> details =
        ex.getBindingResult().getFieldErrors().stream()
            .map(err -> err.getField() + ": " + err.getDefaultMessage())
            .toList();
    return ResponseEntity.badRequest()
        .body(ApiErrorResponse.of(400, "Bad Request", "Validation failed", details));
  }

  @ExceptionHandler(HttpMessageNotReadableException.class)
  public ResponseEntity<ApiErrorResponse> handleUnreadable(HttpMessageNotReadableException ex) {
    if (ex.getCause() instanceof MaxUploadSizeExceededException
        || (ex.getCause() != null
            && ex.getCause().getCause() instanceof MaxUploadSizeExceededException)) {
      return payloadTooLarge();
    }
    return ResponseEntity.badRequest()
        .body(
            ApiErrorResponse.of(
                400,
                "Bad Request",
                "Malformed JSON request or invalid field format",
                List.of()));
  }

  @ExceptionHandler(IllegalArgumentException.class)
  public ResponseEntity<ApiErrorResponse> handleIllegalArgument(IllegalArgumentException ex) {
    return ResponseEntity.badRequest()
        .body(ApiErrorResponse.of(400, "Bad Request", ex.getMessage(), List.of()));
  }

  @ExceptionHandler(MethodArgumentTypeMismatchException.class)
  public ResponseEntity<ApiErrorResponse> handleTypeMismatch(
      MethodArgumentTypeMismatchException ex) {
    return ResponseEntity.badRequest()
        .body(
            ApiErrorResponse.of(
                400, "Bad Request", "Invalid parameter: " + ex.getName(), List.of()));
  }

  @ExceptionHandler(IncidentNotFoundException.class)
  public ResponseEntity<ApiErrorResponse> handleIncidentNotFound(IncidentNotFoundException ex) {
    return ResponseEntity.status(HttpStatus.NOT_FOUND)
        .body(ApiErrorResponse.of(404, "Not Found", ex.getMessage(), List.of()));
  }

  @ExceptionHandler(AiServiceException.class)
  public ResponseEntity<ApiErrorResponse> handleAiServiceError(AiServiceException ex) {
    HttpStatus status = HttpStatus.resolve(ex.getStatusCode());
    String reason = status != null ? status.getReasonPhrase() : "Bad Gateway";
    return ResponseEntity.status(ex.getStatusCode())
        .body(ApiErrorResponse.of(ex.getStatusCode(), reason, ex.getMessage(), List.of()));
  }

  @ExceptionHandler(MaxUploadSizeExceededException.class)
  public ResponseEntity<ApiErrorResponse> handleMaxSize(MaxUploadSizeExceededException ex) {
    return payloadTooLarge();
  }

  @ExceptionHandler(Exception.class)
  public ResponseEntity<ApiErrorResponse> handleUnexpected(Exception ex) {
    return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
        .body(
            ApiErrorResponse.of(
                500, "Internal Server Error", "An unexpected error occurred", List.of()));
  }

  private ResponseEntity<ApiErrorResponse> payloadTooLarge() {
    return ResponseEntity.status(413)
        .body(
            ApiErrorResponse.of(
                413, "Payload Too Large", "Request body exceeds 1 MB limit", List.of()));
  }

  private static final class BoundedHttpInputMessage implements HttpInputMessage {
    private final HttpInputMessage delegate;
    private final long maxBytes;

    private BoundedHttpInputMessage(HttpInputMessage delegate, long maxBytes) {
      this.delegate = delegate;
      this.maxBytes = maxBytes;
    }

    @Override
    public InputStream getBody() throws IOException {
      return new BoundedInputStream(delegate.getBody(), maxBytes);
    }

    @Override
    public HttpHeaders getHeaders() {
      return delegate.getHeaders();
    }
  }

  private static final class BoundedInputStream extends FilterInputStream {
    private final long maxBytes;
    private long bytesRead = 0;

    private BoundedInputStream(InputStream in, long maxBytes) {
      super(in);
      this.maxBytes = maxBytes;
    }

    @Override
    public int read() throws IOException {
      int b = super.read();
      if (b != -1 && ++bytesRead > maxBytes) {
        throw new MaxUploadSizeExceededException(maxBytes);
      }
      return b;
    }

    @Override
    public int read(byte[] b, int off, int len) throws IOException {
      int count = super.read(b, off, len);
      if (count > 0) {
        bytesRead += count;
        if (bytesRead > maxBytes) {
          throw new MaxUploadSizeExceededException(maxBytes);
        }
      }
      return count;
    }
  }
}
