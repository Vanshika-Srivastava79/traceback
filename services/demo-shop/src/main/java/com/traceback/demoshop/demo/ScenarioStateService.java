package com.traceback.demoshop.demo;

import java.util.EnumMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.stereotype.Service;

/**
 * Holds active failure scenarios in memory. All scenarios start inactive so normal operation is
 * deterministic and stable by default.
 */
@Service
public class ScenarioStateService {

  private final Set<FailureScenario> activeScenarios = ConcurrentHashMap.newKeySet();
  private final AtomicInteger elevatedPaymentCounter = new AtomicInteger(0);

  public void activate(FailureScenario scenario) {
    activeScenarios.add(scenario);
    if (scenario == FailureScenario.ELEVATED_PAYMENT_FAILURE_RATE) {
      elevatedPaymentCounter.set(0);
    }
  }

  public void deactivate(FailureScenario scenario) {
    activeScenarios.remove(scenario);
    if (scenario == FailureScenario.ELEVATED_PAYMENT_FAILURE_RATE) {
      elevatedPaymentCounter.set(0);
    }
  }

  public void deactivateAll() {
    activeScenarios.clear();
    elevatedPaymentCounter.set(0);
  }

  public boolean isActive(FailureScenario scenario) {
    return activeScenarios.contains(scenario);
  }

  /**
   * Deterministically fails 2 out of every 3 payments when {@code ELEVATED_PAYMENT_FAILURE_RATE}
   * is active.
   */
  public boolean shouldFailElevatedPayment() {
    if (!isActive(FailureScenario.ELEVATED_PAYMENT_FAILURE_RATE)) {
      return false;
    }
    int attempt = elevatedPaymentCounter.incrementAndGet();
    return attempt % 3 != 0;
  }

  public Map<FailureScenario, Boolean> listStates() {
    Map<FailureScenario, Boolean> states = new EnumMap<>(FailureScenario.class);
    for (FailureScenario scenario : FailureScenario.values()) {
      states.put(scenario, activeScenarios.contains(scenario));
    }
    return states;
  }
}
