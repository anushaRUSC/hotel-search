package com.example.hotelsearch.search;

import com.example.hotelsearch.fault.DependencyService;
import com.example.hotelsearch.fault.ExperimentContext;
import com.example.hotelsearch.model.ComparisonOperator;
import com.example.hotelsearch.model.Constraint;
import com.example.hotelsearch.model.Constraint.BooleanValue;
import com.example.hotelsearch.model.Constraint.NumericValue;
import com.example.hotelsearch.model.ConstraintField;
import com.example.hotelsearch.model.Hotel;
import com.example.hotelsearch.model.SearchCriteria;
import com.example.hotelsearch.search.SearchOrchestrator.DependencyOutcomes;
import com.example.hotelsearch.service.AmenitiesService.Amenities;
import com.example.hotelsearch.service.DependencyResult;
import com.example.hotelsearch.service.DependencyStatus;
import com.example.hotelsearch.service.InventoryService.InventoryHotel;
import com.example.hotelsearch.verification.ConstraintVerification;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static com.example.hotelsearch.verification.VerificationState.SATISFIED;
import static com.example.hotelsearch.verification.VerificationState.UNVERIFIED;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

class SearchOrchestratorTest {
    @ParameterizedTest
    @CsvSource({
            "EQ, 4.0, true", "EQ, 4.01, false",
            "LT, 4, false", "LT, 4.01, true",
            "LTE, 4, true", "LTE, 3.99, false",
            "GT, 4, false", "GT, 3.99, true",
            "GTE, 4, true", "GTE, 4.01, false"
    })
    void comparesDecimalsAndHandlesBoundaries(ComparisonOperator operator, String expected, boolean matches) {
        Hotel observed = new Hotel("a", "Alpha", "Austin", null, new BigDecimal("4.00"), null, null, null, null);
        assertEquals(matches, numeric(ConstraintField.GUEST_RATING, operator, expected).matches(observed));
    }

    @Test
    void aggregatesEachServiceInStableOrderAndPreservesMissingFalseAndZero() {
        InventoryHotel first = new InventoryHotel("a", "Alpha", "Austin");
        InventoryHotel second = new InventoryHotel("b", "Beta", "Austin");
        List<String> expectedIds = List.of("a", "b");
        SearchOrchestrator orchestrator = new SearchOrchestrator((city, context) -> {
            assertEquals("Austin", city);
            assertSame(ExperimentContext.NO_FAILURE, context);
            return new DependencyResult<>(DependencyService.INVENTORY, Map.of("b", second, "a", first), Set.of());
        }, (ids, context) -> {
            assertEquals(expectedIds, ids);
            assertSame(ExperimentContext.NO_FAILURE, context);
            return new DependencyResult<>(DependencyService.PRICING, Map.of("a", BigDecimal.ZERO), Set.of());
        }, (ids, context) -> {
            assertEquals(expectedIds, ids);
            assertSame(ExperimentContext.NO_FAILURE, context);
            return new DependencyResult<>(DependencyService.RATINGS,
                    Map.of("a", new BigDecimal("4.25"), "b", new BigDecimal("4.5")), Set.of());
        }, (ids, context) -> {
            assertEquals(expectedIds, ids);
            assertSame(ExperimentContext.NO_FAILURE, context);
            return new DependencyResult<>(DependencyService.AMENITIES, Map.of("a", new Amenities(false, true, null)), Set.of());
        }, (ids, context) -> {
            assertEquals(expectedIds, ids);
            assertSame(ExperimentContext.NO_FAILURE, context);
            return new DependencyResult<>(DependencyService.CANCELLATION, Map.of("a", false), Set.of());
        });

        List<Hotel> all = orchestrator.search(new SearchCriteria("Austin", List.of()));
        assertEquals(expectedIds, all.stream().map(Hotel::id).toList());
        Hotel alpha = all.getFirst();
        assertEquals(BigDecimal.ZERO, alpha.nightlyPrice());
        assertEquals(new BigDecimal("4.25"), alpha.guestRating());
        assertFalse(alpha.freeWifi());
        assertTrue(alpha.parking());
        assertNull(alpha.breakfast());
        assertFalse(alpha.freeCancellation());
        assertNull(all.getLast().nightlyPrice());
        assertNull(all.getLast().freeWifi());
        assertNull(all.getLast().freeCancellation());

        Constraint zero = numeric(ConstraintField.NIGHTLY_PRICE, ComparisonOperator.EQ, "0.00");
        Constraint noWifi = new Constraint(ConstraintField.FREE_WIFI, ComparisonOperator.EQ, new BooleanValue(false));
        Constraint highRating = numeric(ConstraintField.GUEST_RATING, ComparisonOperator.GTE, "4.5");
        assertEquals(List.of(alpha), orchestrator.search(new SearchCriteria("Austin", List.of(zero))));
        assertEquals(List.of(alpha), orchestrator.search(new SearchCriteria("Austin", List.of(noWifi))));
        assertEquals(List.of(), orchestrator.search(new SearchCriteria("Austin", List.of(zero, highRating))));
    }

    @Test
    void retainsFailedInventoryAndSkipsDependentCallsWithoutCandidates() {
        ExperimentContext context = new ExperimentContext("INVENTORY_FAILURE", 1);
        DependencyResult<InventoryHotel> failure = new DependencyResult<>(DependencyService.INVENTORY, Map.of(), Set.of("a"));
        SearchOrchestrator orchestrator = new SearchOrchestrator((city, actualContext) -> failure,
                (ids, actualContext) -> fail("unexpected pricing call"),
                (ids, actualContext) -> fail("unexpected ratings call"),
                (ids, actualContext) -> fail("unexpected amenities call"),
                (ids, actualContext) -> fail("unexpected cancellation call"));

        SearchExecutionResult result = orchestrator.executeSearch(new SearchCriteria("Austin", List.of()), context);
        DependencyOutcomes outcomes = result.dependencyOutcomes();
        assertSame(failure, outcomes.inventory());
        assertEquals(DependencyStatus.FAILURE, outcomes.inventory().status());
        assertTrue(outcomes.candidates().isEmpty());
        assertTrue(outcomes.attributes().isEmpty());
        assertTrue(result.candidates().isEmpty());
        assertTrue(result.hasCriticalFailure());
        assertThrows(IllegalStateException.class, () -> orchestrator.search(new SearchCriteria("Austin", List.of())));
    }

    @Test
    void defersOnlyActualPerHotelFailuresWhilePreservingObservedZeroAndFalse() {
        ExperimentContext context = new ExperimentContext("PRICING_PARTIAL", 1);
        DependencyResult<InventoryHotel> inventory = new DependencyResult<>(DependencyService.INVENTORY, Map.of(
                "a", new InventoryHotel("a", "Alpha", "Austin"),
                "b", new InventoryHotel("b", "Beta", "Austin"),
                "c", new InventoryHotel("c", "Gamma", "Austin")), Set.of());
        DependencyResult<BigDecimal> pricing = new DependencyResult<>(DependencyService.PRICING,
                Map.of("a", BigDecimal.ZERO), Set.of("b"));
        Amenities withoutWifi = new Amenities(false, null, null);
        SearchOrchestrator orchestrator = new SearchOrchestrator((city, actualContext) -> {
            assertSame(context, actualContext);
            return inventory;
        }, (ids, actualContext) -> {
            assertSame(context, actualContext);
            return pricing;
        }, (ids, actualContext) -> {
            assertSame(context, actualContext);
            return new DependencyResult<>(DependencyService.RATINGS, Map.of(), Set.of());
        }, (ids, actualContext) -> {
            assertSame(context, actualContext);
            return new DependencyResult<>(DependencyService.AMENITIES,
                    Map.of("a", withoutWifi, "b", withoutWifi, "c", withoutWifi), Set.of());
        }, (ids, actualContext) -> {
            assertSame(context, actualContext);
            return new DependencyResult<>(DependencyService.CANCELLATION, Map.of(), Set.of());
        });
        Constraint zero = numeric(ConstraintField.NIGHTLY_PRICE, ComparisonOperator.EQ, "0.00");
        Constraint noWifi = new Constraint(ConstraintField.FREE_WIFI, ComparisonOperator.EQ, new BooleanValue(false));

        SearchExecutionResult result = orchestrator.executeSearch(new SearchCriteria("Austin", List.of(zero, noWifi)), context);

        assertEquals(List.of("a", "b"), result.candidates().stream().map(Hotel::id).toList());
        assertEquals(BigDecimal.ZERO, result.candidates().getFirst().nightlyPrice());
        assertFalse(result.candidates().getFirst().freeWifi());
        assertNull(result.candidates().getLast().nightlyPrice());
        assertFalse(result.candidates().getLast().freeWifi());
        assertEquals(List.of(new ConstraintVerification(zero, SATISFIED), new ConstraintVerification(noWifi, SATISFIED)),
                result.eligibleHotels().getFirst().constraintVerifications());
        assertEquals(List.of(new ConstraintVerification(zero, UNVERIFIED), new ConstraintVerification(noWifi, SATISFIED)),
                result.eligibleHotels().getLast().constraintVerifications());
        assertSame(pricing, result.dependencyOutcomes().attributes().orElseThrow().pricing());
    }

    private static Constraint numeric(ConstraintField field, ComparisonOperator operator, String value) {
        return new Constraint(field, operator, new NumericValue(new BigDecimal(value)));
    }
}
