package com.example.hotelsearch.fault;

public record ExperimentContext(String scenarioId, int attempt) {
    public static final ExperimentContext NO_FAILURE = new ExperimentContext("NO_FAILURE", 1);

    public ExperimentContext {
        if (scenarioId == null || scenarioId.isBlank()) {
            throw new IllegalArgumentException("experiment scenario ID must be nonblank");
        }
        if (attempt != 1 && attempt != 2) {
            throw new IllegalArgumentException("experiment attempt must be 1 or 2");
        }
    }
}
