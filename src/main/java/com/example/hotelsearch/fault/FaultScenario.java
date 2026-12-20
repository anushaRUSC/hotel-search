package com.example.hotelsearch.fault;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public record FaultScenario(String id, String description, Map<String, List<FailureDefinition>> attempts) {
    public FaultScenario {
        if (attempts != null) {
            // Keep null entries until validation can report their attempt and list position.
            Map<String, List<FailureDefinition>> copy = new LinkedHashMap<>();
            attempts.forEach((attempt, failures) -> copy.put(attempt,
                    failures == null ? null : Collections.unmodifiableList(new ArrayList<>(failures))));
            attempts = Collections.unmodifiableMap(copy);
        }
    }
}
