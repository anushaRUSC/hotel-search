package com.example.hotelsearch.fault;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.core.io.ClassPathResource;

import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static com.example.hotelsearch.fault.DependencyService.AMENITIES;
import static com.example.hotelsearch.fault.DependencyService.PRICING;
import static com.example.hotelsearch.fault.DependencyService.RATINGS;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class FaultInjectorTest {
    private static final Set<String> HOTELS = Set.of("boston-01", "boston-02", "boston-03");
    private static final Set<String> SELECTED = Set.of("boston-01", "boston-03");
    private static final String TEMPORARY = "RATINGS_TEMPORARY";
    private static final String SELECTED_TEMPORARY = "RATINGS_PARTIAL_TEMPORARY";
    private static final String PARTIAL_RECOVERY = "MULTIPLE_DEPENDENCIES_PARTIAL_RECOVERY";
    private static final FaultScenarioRepository SCENARIOS = new FaultScenarioRepository(
            new ClassPathResource("fault-scenarios.json"), HOTELS::contains);
    private static final FaultInjector INJECTOR = new FaultInjector(SCENARIOS);

    @Test
    void healthyControlAffectsNoServiceOnEitherAttempt() {
        for (DependencyService service : DependencyService.values()) {
            assertEquals(Set.of(), evaluate("NO_FAILURE", 1, service, HOTELS));
            assertEquals(Set.of(), evaluate("NO_FAILURE", 2, service, HOTELS));
        }
    }

    @Test
    void completeFailureUsesOnlyTheHotelIdsSuppliedByTheCaller() {
        Set<String> requested = Set.of("boston-01", "caller-supplied-hotel");
        assertEquals(requested, evaluate(TEMPORARY, 1, RATINGS, requested));
        assertEquals(Set.of(), evaluate(TEMPORARY, 1, PRICING, requested));
    }

    @Test
    void selectedFailureAffectsOnlyTheIntersection() {
        assertEquals(SELECTED, evaluate(SELECTED_TEMPORARY, 1, RATINGS, HOTELS));
        assertEquals(Set.of("boston-01"), evaluate(SELECTED_TEMPORARY, 1, RATINGS, Set.of("boston-01", "boston-02")));
        assertEquals(Set.of(), evaluate(SELECTED_TEMPORARY, 1, RATINGS, Set.of("boston-02")));
    }

    @Test
    void selectedFailureUsesExactHotelIds() {
        Set<String> requested = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        requested.add("BOSTON-01");
        assertEquals(Set.of(), evaluate(SELECTED_TEMPORARY, 1, RATINGS, requested));
    }

    @Test
    void emptyHotelSetProducesNoFailureForEitherScope() {
        assertEquals(Set.of(), evaluate(TEMPORARY, 1, RATINGS, Set.of()));
        assertEquals(Set.of(), evaluate(SELECTED_TEMPORARY, 1, RATINGS, Set.of()));
    }

    @Test
    void temporaryFailuresRecoverOnSecondAttemptRegardlessOfEvaluationOrder() {
        Set<String> secondBeforeFirst = evaluate(TEMPORARY, 2, RATINGS, HOTELS);
        Set<String> first = evaluate(TEMPORARY, 1, RATINGS, HOTELS);
        Set<String> second = evaluate(TEMPORARY, 2, RATINGS, HOTELS);
        assertEquals(HOTELS, first);
        assertEquals(Set.of(), second);
        assertEquals(second, secondBeforeFirst);
        assertEquals(first, evaluate(TEMPORARY, 1, RATINGS, HOTELS));
        assertEquals(Set.of(), evaluate(SELECTED_TEMPORARY, 2, RATINGS, HOTELS));
        assertEquals(SELECTED, evaluate(SELECTED_TEMPORARY, 1, RATINGS, HOTELS));
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 2})
    void persistentFailuresAffectBothAttempts(int attempt) {
        assertEquals(HOTELS, evaluate("RATINGS_PERSISTENT", attempt, RATINGS, HOTELS));
        assertEquals(SELECTED, evaluate("RATINGS_PARTIAL_PERSISTENT", attempt, RATINGS, HOTELS));
    }

    @Test
    void evaluatesSimultaneousFailuresAndPartialRecoveryInEitherDependencyOrder() {
        assertEquals(HOTELS, evaluate(PARTIAL_RECOVERY, 1, RATINGS, HOTELS));
        assertEquals(Set.of("boston-02"), evaluate(PARTIAL_RECOVERY, 1, AMENITIES, HOTELS));
        assertEquals(Set.of("boston-02"), evaluate(PARTIAL_RECOVERY, 1, AMENITIES, HOTELS));
        assertEquals(HOTELS, evaluate(PARTIAL_RECOVERY, 1, RATINGS, HOTELS));
        assertEquals(Set.of(), evaluate(PARTIAL_RECOVERY, 2, AMENITIES, HOTELS));
        assertEquals(HOTELS, evaluate(PARTIAL_RECOVERY, 2, RATINGS, HOTELS));
    }

    @Test
    void leavesConfigurationAndCallerCollectionIntactAcrossScenarios() {
        Set<String> requested = new HashSet<>(HOTELS);
        Set<String> complete = evaluate(TEMPORARY, 1, RATINGS, requested);
        Set<String> subset = evaluate(SELECTED_TEMPORARY, 1, RATINGS, requested);
        assertEquals(Set.of(), evaluate("NO_FAILURE", 1, RATINGS, requested));
        assertEquals(SELECTED, evaluate(SELECTED_TEMPORARY, 1, RATINGS, requested));
        assertEquals(HOTELS, requested);

        FailureDefinition selectedFailure = new FailureDefinition(
                RATINGS, HotelScope.SELECTED_HOTELS, List.of("boston-01", "boston-03"));
        assertEquals(Map.of("1", List.of(selectedFailure), "2", List.of()),
                SCENARIOS.findById(SELECTED_TEMPORARY).orElseThrow().attempts());
        requested.clear();
        assertEquals(HOTELS, complete);
        assertEquals(SELECTED, subset);
        assertThrows(UnsupportedOperationException.class, () -> complete.add("boston-04"));
        assertThrows(UnsupportedOperationException.class, () -> subset.remove("boston-01"));
    }

    @Test
    void rejectsInvalidDirectInvocationEvenWhenNoFailureWouldMatch() {
        ExperimentContext context = new ExperimentContext("NO_FAILURE", 1);
        assertThrows(IllegalArgumentException.class, () -> INJECTOR.evaluate(null, RATINGS, HOTELS));
        assertThrows(IllegalArgumentException.class, () -> INJECTOR.evaluate(context, null, HOTELS));
        assertThrows(IllegalArgumentException.class, () -> INJECTOR.evaluate(context, RATINGS, null));
        assertThrows(IllegalArgumentException.class, () -> INJECTOR.evaluate(context, RATINGS, Collections.singleton(null)));
        assertThrows(IllegalArgumentException.class, () -> INJECTOR.evaluate(context, RATINGS, Set.of(" ")));
        assertThrows(IllegalArgumentException.class, () -> evaluate("UNKNOWN", 1, RATINGS, Set.of()));
    }

    @ParameterizedTest
    @CsvSource({", 1", "' ', 1", "NO_FAILURE, 0", "NO_FAILURE, 3"})
    void rejectsInvalidDirectContexts(String scenarioId, int attempt) {
        assertThrows(IllegalArgumentException.class, () -> new ExperimentContext(scenarioId, attempt));
    }

    @Test
    void concurrentEvaluationsWithDifferentInputsStayIsolated() throws Exception {
        assertConcurrentDecisions(List.of(
                () -> evaluate(TEMPORARY, 2, RATINGS, HOTELS),
                () -> evaluate(PARTIAL_RECOVERY, 1, AMENITIES, HOTELS),
                () -> evaluate(SELECTED_TEMPORARY, 1, RATINGS, HOTELS),
                () -> evaluate(PARTIAL_RECOVERY, 2, RATINGS, HOTELS)),
                List.of(Set.of(), Set.of("boston-02"), SELECTED, HOTELS));
    }

    @Test
    void concurrentEvaluationsWithIdenticalInputsAgree() throws Exception {
        Callable<Set<String>> evaluation = () -> evaluate(SELECTED_TEMPORARY, 1, RATINGS, HOTELS);
        assertConcurrentDecisions(List.of(evaluation, evaluation, evaluation, evaluation),
                List.of(SELECTED, SELECTED, SELECTED, SELECTED));
    }

    private static Set<String> evaluate(String id, int attempt, DependencyService service, Set<String> hotels) {
        return INJECTOR.evaluate(new ExperimentContext(id, attempt), service, hotels).affectedHotelIds();
    }

    private static void assertConcurrentDecisions(List<Callable<Set<String>>> evaluations, List<Set<String>> expected)
            throws Exception {
        CyclicBarrier barrier = new CyclicBarrier(evaluations.size());
        List<Callable<Set<String>>> tasks = evaluations.stream().<Callable<Set<String>>>map(evaluation -> () -> {
            barrier.await(5, TimeUnit.SECONDS);
            return evaluation.call();
        }).toList();
        try (ExecutorService executor = Executors.newFixedThreadPool(tasks.size())) {
            List<Future<Set<String>>> futures = executor.invokeAll(tasks, 10, TimeUnit.SECONDS);
            for (int i = 0; i < futures.size(); i++) {
                assertEquals(expected.get(i), futures.get(i).get());
            }
        }
    }
}
