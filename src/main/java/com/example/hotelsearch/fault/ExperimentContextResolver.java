package com.example.hotelsearch.fault;

import org.springframework.stereotype.Component;

@Component
public final class ExperimentContextResolver {
    private final FaultScenarioRepository scenarios;

    public ExperimentContextResolver(FaultScenarioRepository scenarios) {
        this.scenarios = scenarios;
    }

    public ExperimentContext resolve(String scenarioId, String attempt) {
        if (scenarioId == null && attempt == null) {
            scenarios.requireById(ExperimentContext.NO_FAILURE.scenarioId());
            return ExperimentContext.NO_FAILURE;
        }
        if (scenarioId == null || attempt == null) {
            throw new IllegalArgumentException("experiment scenario ID and attempt must be supplied together");
        }
        int attemptNumber = switch (attempt) {
            case "1" -> 1;
            case "2" -> 2;
            default -> throw new IllegalArgumentException("experiment attempt must be 1 or 2");
        };
        ExperimentContext context = new ExperimentContext(scenarioId, attemptNumber);
        scenarios.requireById(context.scenarioId());
        return context;
    }
}
