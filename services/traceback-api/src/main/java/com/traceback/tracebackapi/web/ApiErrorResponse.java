package com.traceback.tracebackapi.web;

import java.time.Instant;
import java.util.List;

/** Generic JSON error response returned to API clients without internal details. */
public record ApiErrorResponse(
    int status, String error, String message, List<String> details, Instant timestamp) {

  public static ApiErrorResponse of(int status, String error, String message, List<String> details) {
    return new ApiErrorResponse(status, error, message, details, Instant.now());
  }
}
