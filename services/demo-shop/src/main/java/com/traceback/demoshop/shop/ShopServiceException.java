package com.traceback.demoshop.shop;

/** Domain exception carrying an HTTP status code and generic client-safe message. */
public class ShopServiceException extends RuntimeException {

  private final int statusCode;

  public ShopServiceException(int statusCode, String message) {
    super(message);
    this.statusCode = statusCode;
  }

  public int getStatusCode() {
    return statusCode;
  }
}
