package com.traceback.demoshop.web;

import com.traceback.demoshop.shop.ShopServiceException;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

/** Global exception handler returning generic JSON error payloads without stack traces. */
@RestControllerAdvice
public class GlobalExceptionHandler {

  public record ApiError(
      OffsetDateTime timestamp, int status, String error, String message, List<String> details) {}

  @ExceptionHandler(ShopServiceException.class)
  public ResponseEntity<ApiError> handleShopException(ShopServiceException ex) {
    HttpStatus status = HttpStatus.resolve(ex.getStatusCode());
    HttpStatus effective = status != null ? status : HttpStatus.INTERNAL_SERVER_ERROR;
    return ResponseEntity.status(effective)
        .body(
            new ApiError(
                OffsetDateTime.now(ZoneOffset.UTC),
                effective.value(),
                effective.getReasonPhrase(),
                ex.getMessage(),
                List.of()));
  }

  @ExceptionHandler(MethodArgumentNotValidException.class)
  public ResponseEntity<ApiError> handleValidation(MethodArgumentNotValidException ex) {
    List<String> details =
        ex.getBindingResult().getFieldErrors().stream()
            .map(err -> err.getField() + ": " + err.getDefaultMessage())
            .toList();
    return ResponseEntity.badRequest()
        .body(
            new ApiError(
                OffsetDateTime.now(ZoneOffset.UTC),
                400,
                "Bad Request",
                "Validation failed",
                details));
  }

  @ExceptionHandler({
    HttpMessageNotReadableException.class,
    MethodArgumentTypeMismatchException.class
  })
  public ResponseEntity<ApiError> handleMalformedRequest() {
    return ResponseEntity.badRequest()
        .body(
            new ApiError(
                OffsetDateTime.now(ZoneOffset.UTC),
                400,
                "Bad Request",
                "Malformed request or invalid parameter",
                List.of()));
  }

  @ExceptionHandler(Exception.class)
  public ResponseEntity<ApiError> handleUnexpected() {
    return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
        .body(
            new ApiError(
                OffsetDateTime.now(ZoneOffset.UTC),
                500,
                "Internal Server Error",
                "An unexpected error occurred",
                List.of()));
  }
}
