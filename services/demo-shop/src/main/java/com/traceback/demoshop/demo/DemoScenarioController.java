package com.traceback.demoshop.demo;

import com.traceback.demoshop.logging.TracebackLogBuffer;
import java.util.Map;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Demo-control endpoints to inspect, activate, and deactivate failure scenarios. */
@RestController
@RequestMapping("/api/demo/scenarios")
public class DemoScenarioController {

  private final ScenarioStateService scenarioStateService;
  private final TracebackLogBuffer logBuffer;

  public DemoScenarioController(
      ScenarioStateService scenarioStateService, TracebackLogBuffer logBuffer) {
    this.scenarioStateService = scenarioStateService;
    this.logBuffer = logBuffer;
  }

  @GetMapping
  public Map<FailureScenario, Boolean> listScenarios() {
    return scenarioStateService.listStates();
  }

  @PostMapping("/{scenario}/activate")
  public Map<FailureScenario, Boolean> activate(@PathVariable FailureScenario scenario) {
    scenarioStateService.activate(scenario);
    logBuffer.record(
        "WARN",
        "Demo failure scenario activated scenario=" + scenario.name(),
        200,
        1L,
        UUID.randomUUID().toString());
    return scenarioStateService.listStates();
  }

  @PostMapping("/{scenario}/deactivate")
  public Map<FailureScenario, Boolean> deactivate(@PathVariable FailureScenario scenario) {
    scenarioStateService.deactivate(scenario);
    logBuffer.record(
        "INFO",
        "Demo failure scenario deactivated scenario=" + scenario.name(),
        200,
        1L,
        UUID.randomUUID().toString());
    return scenarioStateService.listStates();
  }

  @PostMapping("/reset")
  public Map<FailureScenario, Boolean> resetAll() {
    scenarioStateService.deactivateAll();
    logBuffer.record(
        "INFO", "All demo failure scenarios reset", 200, 1L, UUID.randomUUID().toString());
    return scenarioStateService.listStates();
  }
}
