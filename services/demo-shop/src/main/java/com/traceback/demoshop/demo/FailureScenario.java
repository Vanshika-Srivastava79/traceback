package com.traceback.demoshop.demo;

/** Controlled failure scenarios that can be toggled for TraceBack demos and tests. */
public enum FailureScenario {
  PAYMENT_GATEWAY_TIMEOUT,
  PAYMENT_HTTP_500,
  ELEVATED_PAYMENT_FAILURE_RATE,
  SLOW_CHECKOUT,
  REFUND_FAILURE
}
