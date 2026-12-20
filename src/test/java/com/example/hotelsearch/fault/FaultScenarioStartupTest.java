package com.example.hotelsearch.fault;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
class FaultScenarioStartupTest {
    private static final FailureDefinition COMPLETE_RATINGS_FAILURE =
            new FailureDefinition(DependencyService.RATINGS, HotelScope.ALL_HOTELS, null);
    private static final FailureDefinition SELECTED_RATINGS_FAILURE = new FailureDefinition(
            DependencyService.RATINGS, HotelScope.SELECTED_HOTELS, List.of("boston-01", "boston-03"));

    @Autowired
    private FaultScenarioRepository repository;

    @Test
    void loadsHealthyControlScenario() {
        assertAttempts("NO_FAILURE", List.of(), List.of());
    }

    @Test
    void loadsCompleteFailurePairWithMatchingInitialConditions() {
        List<FailureDefinition> failed = List.of(COMPLETE_RATINGS_FAILURE);
        assertAttempts("RATINGS_TEMPORARY", failed, List.of());
        assertAttempts("RATINGS_PERSISTENT", failed, failed);
    }

    @Test
    void loadsSelectedHotelFailurePairWithMatchingInitialConditions() {
        List<FailureDefinition> failed = List.of(SELECTED_RATINGS_FAILURE);
        assertAttempts("RATINGS_PARTIAL_TEMPORARY", failed, List.of());
        assertAttempts("RATINGS_PARTIAL_PERSISTENT", failed, failed);
    }

    @Test
    void loadsSimultaneousFailuresWithPartialRecovery() {
        FailureDefinition amenities = new FailureDefinition(
                DependencyService.AMENITIES, HotelScope.SELECTED_HOTELS, List.of("boston-02"));
        assertAttempts("MULTIPLE_DEPENDENCIES_PARTIAL_RECOVERY", List.of(COMPLETE_RATINGS_FAILURE, amenities),
                List.of(COMPLETE_RATINGS_FAILURE));
    }

    private void assertAttempts(String id, List<FailureDefinition> first, List<FailureDefinition> second) {
        assertEquals(Map.of("1", first, "2", second), repository.findById(id).orElseThrow().attempts());
    }
}
