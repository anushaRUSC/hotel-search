package com.example.hotelsearch.search;

import com.example.hotelsearch.fault.ExperimentContext;
import com.example.hotelsearch.search.SearchOrchestrator.DependencyOutcomes;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.math.BigDecimal;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static com.example.hotelsearch.service.DependencyStatus.FAILURE;
import static com.example.hotelsearch.service.DependencyStatus.PARTIAL_FAILURE;
import static com.example.hotelsearch.service.DependencyStatus.SUCCESS;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
class DependencyExecutionIntegrationTest {
    @Autowired
    private SearchOrchestrator orchestrator;

    @Test
    void completeRatingsFailureRecoversAndRemainsIndependentOfAttemptOrder() {
        var healthy = orchestrator.executeDependencies("Boston", ExperimentContext.NO_FAILURE);
        var secondBeforeFirst = execute("RATINGS_TEMPORARY", 2);
        var first = execute("RATINGS_TEMPORARY", 1);
        var ratingFailure = first.attributes().orElseThrow().ratings();
        assertTrue(first.hasFailures());
        assertEquals(FAILURE, ratingFailure.status());
        assertEquals(Map.of(), ratingFailure.availableData());
        assertEquals(healthy.inventory().availableData().keySet(), ratingFailure.unavailableHotelIds());
        assertEquals(new BigDecimal("4.8"), secondBeforeFirst.attributes().orElseThrow().ratings().availableData().get("boston-02"));
        assertEquals(healthy, secondBeforeFirst);
        assertEquals(secondBeforeFirst, execute("RATINGS_TEMPORARY", 2));
        assertEquals(first, execute("RATINGS_TEMPORARY", 1));
        assertEquals(healthy, orchestrator.executeDependencies("Boston", ExperimentContext.NO_FAILURE));
    }

    @Test
    void completeAndPartialPersistentFailuresRepeatWithoutSuppressingUnrelatedData() {
        var healthy = orchestrator.executeDependencies("Boston", ExperimentContext.NO_FAILURE).attributes().orElseThrow();
        var first = execute("RATINGS_PERSISTENT", 1).attributes().orElseThrow();
        assertEquals(FAILURE, first.ratings().status());
        assertEquals(first, execute("RATINGS_PERSISTENT", 2).attributes().orElseThrow());
        assertEquals(healthy.pricing(), first.pricing());
        assertEquals(healthy.amenities(), first.amenities());
        assertEquals(healthy.cancellation(), first.cancellation());

        var selected = execute("RATINGS_PARTIAL_PERSISTENT", 1).attributes().orElseThrow().ratings();
        assertEquals(PARTIAL_FAILURE, selected.status());
        assertEquals(Set.of("boston-01", "boston-03"), selected.unavailableHotelIds());
        assertEquals(selected, execute("RATINGS_PARTIAL_PERSISTENT", 2).attributes().orElseThrow().ratings());
    }

    @Test
    void partialTemporaryFailureReturnsOnlyObservedRatingsUntilRetry() {
        var first = execute("RATINGS_PARTIAL_TEMPORARY", 1).attributes().orElseThrow().ratings();
        assertEquals(PARTIAL_FAILURE, first.status());
        assertEquals(Set.of("boston-01", "boston-03"), first.unavailableHotelIds());
        assertEquals(8, first.availableData().size());
        assertEquals(new BigDecimal("4.8"), first.availableData().get("boston-02"));
        assertFalse(first.availableData().containsKey("boston-01"));
        assertFalse(first.availableData().containsKey("boston-03"));

        var second = execute("RATINGS_PARTIAL_TEMPORARY", 2).attributes().orElseThrow().ratings();
        assertEquals(SUCCESS, second.status());
        assertEquals(10, second.availableData().size());
        assertEquals(new BigDecimal("4.1"), second.availableData().get("boston-01"));
        assertEquals(new BigDecimal("3.5"), second.availableData().get("boston-03"));
    }

    @Test
    void multipleServicesFailIndependentlyAndOnlyAmenitiesRecovers() {
        var healthy = orchestrator.executeDependencies("Boston", ExperimentContext.NO_FAILURE).attributes().orElseThrow();
        var first = execute("MULTIPLE_DEPENDENCIES_PARTIAL_RECOVERY", 1).attributes().orElseThrow();
        var second = execute("MULTIPLE_DEPENDENCIES_PARTIAL_RECOVERY", 2).attributes().orElseThrow();
        assertEquals(FAILURE, first.ratings().status());
        assertEquals(first.ratings(), second.ratings());
        assertEquals(PARTIAL_FAILURE, first.amenities().status());
        assertEquals(Set.of("boston-02"), first.amenities().unavailableHotelIds());
        assertFalse(first.amenities().availableData().containsKey("boston-02"));
        assertEquals(healthy.amenities(), second.amenities());
        assertEquals(healthy.pricing(), first.pricing());
        assertEquals(healthy.cancellation(), first.cancellation());
    }

    @Test
    void concurrentScenarioAttemptsProduceTheSameResultsAsIsolatedCalls() throws Exception {
        var recovered = execute("RATINGS_TEMPORARY", 2);
        var failed = execute("MULTIPLE_DEPENDENCIES_PARTIAL_RECOVERY", 1);
        var start = new CyclicBarrier(2);
        try (var executor = Executors.newFixedThreadPool(2)) {
            var first = executor.submit(() -> {
                start.await(5, TimeUnit.SECONDS);
                return execute("MULTIPLE_DEPENDENCIES_PARTIAL_RECOVERY", 1);
            });
            var second = executor.submit(() -> {
                start.await(5, TimeUnit.SECONDS);
                return execute("RATINGS_TEMPORARY", 2);
            });
            assertEquals(failed, first.get(10, TimeUnit.SECONDS));
            assertEquals(recovered, second.get(10, TimeUnit.SECONDS));
        }
    }

    private DependencyOutcomes execute(String id, int attempt) {
        return orchestrator.executeDependencies("Boston", new ExperimentContext(id, attempt));
    }
}
