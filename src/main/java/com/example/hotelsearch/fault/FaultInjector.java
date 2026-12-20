package com.example.hotelsearch.fault;

import org.springframework.stereotype.Component;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

@Component
public final class FaultInjector {
    private final FaultScenarioRepository scenarios;

    public FaultInjector(FaultScenarioRepository scenarios) {
        this.scenarios = scenarios;
    }

    public FaultDecision evaluate(ExperimentContext context, DependencyService service, Set<String> hotelIds) {
        if (context == null || service == null || hotelIds == null) {
            throw new IllegalArgumentException("experiment context, dependency service and requested hotel IDs are required");
        }
        for (String hotelId : hotelIds) {
            if (hotelId == null || hotelId.isBlank()) {
                throw new IllegalArgumentException("requested hotel IDs must be nonblank");
            }
        }

        FaultScenario scenario = scenarios.requireById(context.scenarioId());
        List<FailureDefinition> failures = scenario.attempts().get(Integer.toString(context.attempt()));
        for (FailureDefinition failure : failures) {
            if (failure.service() == service) {
                return switch (failure.hotelScope()) {
                    case ALL_HOTELS -> new FaultDecision(hotelIds);
                    case SELECTED_HOTELS -> {
                        Set<String> affected = new HashSet<>(hotelIds);
                        affected.retainAll(failure.hotelIds());
                        yield new FaultDecision(affected);
                    }
                };
            }
        }
        return new FaultDecision(Set.of());
    }
}
