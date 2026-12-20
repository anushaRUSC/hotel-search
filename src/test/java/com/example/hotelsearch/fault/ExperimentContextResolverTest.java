package com.example.hotelsearch.fault;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.core.io.ClassPathResource;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ExperimentContextResolverTest {
    private static final String SCENARIO = "RATINGS_TEMPORARY";
    private static final ExperimentContextResolver RESOLVER = new ExperimentContextResolver(new FaultScenarioRepository(
            new ClassPathResource("fault-scenarios.json"), Set.of("boston-01", "boston-02", "boston-03")::contains));

    @ParameterizedTest
    @CsvSource({"1, 1", "2, 2"})
    void resolvesConfiguredScenarioAndAttempt(String attempt, int expectedAttempt) {
        assertEquals(new ExperimentContext(SCENARIO, expectedAttempt), RESOLVER.resolve(SCENARIO, attempt));
    }

    @Test
    void defaultsToHealthyFirstAttemptWhenBothParametersAreAbsent() {
        assertEquals(new ExperimentContext("NO_FAILURE", 1), RESOLVER.resolve(null, null));
    }

    @Test
    void requiresScenarioAndAttemptTogether() {
        assertThrows(IllegalArgumentException.class, () -> RESOLVER.resolve(null, "1"));
        assertThrows(IllegalArgumentException.class, () -> RESOLVER.resolve(SCENARIO, null));
    }

    @ParameterizedTest
    @ValueSource(strings = {"MISSING", "ratings_temporary", " RATINGS_TEMPORARY"})
    void rejectsUnknownScenarioId(String scenarioId) {
        IllegalArgumentException error = assertThrows(IllegalArgumentException.class, () -> RESOLVER.resolve(scenarioId, "1"));
        assertTrue(error.getMessage().contains(scenarioId));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " \t"})
    void rejectsExplicitlyBlankScenarioId(String scenarioId) {
        assertThrows(IllegalArgumentException.class, () -> RESOLVER.resolve(scenarioId, "1"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " \t", "retry", "1.0", "1 ", "01", "+1", "0", "3", "-1", "99999999999999999999"})
    void rejectsBlankMalformedOrUnsupportedAttempts(String attempt) {
        assertThrows(IllegalArgumentException.class, () -> RESOLVER.resolve(SCENARIO, attempt));
    }
}
