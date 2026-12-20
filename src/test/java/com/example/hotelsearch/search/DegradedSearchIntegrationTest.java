package com.example.hotelsearch.search;

import com.example.hotelsearch.fault.ExperimentContext;
import com.example.hotelsearch.model.ComparisonOperator;
import com.example.hotelsearch.model.Constraint;
import com.example.hotelsearch.model.Constraint.BooleanValue;
import com.example.hotelsearch.model.Constraint.NumericValue;
import com.example.hotelsearch.model.ConstraintField;
import com.example.hotelsearch.model.Hotel;
import com.example.hotelsearch.model.SearchCriteria;
import com.example.hotelsearch.search.SearchOrchestrator.AttributeOutcomes;
import com.example.hotelsearch.service.DependencyResult;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.math.BigDecimal;
import java.util.List;
import java.util.Set;

import static com.example.hotelsearch.service.DependencyStatus.FAILURE;
import static com.example.hotelsearch.service.DependencyStatus.PARTIAL_FAILURE;
import static com.example.hotelsearch.service.DependencyStatus.SUCCESS;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
class DegradedSearchIntegrationTest {
    private static final Constraint PRICE_LIMIT = priceBelow("200");
    private static final Constraint MINIMUM_RATING = new Constraint(ConstraintField.GUEST_RATING,
            ComparisonOperator.GTE, new NumericValue(new BigDecimal("4")));
    private static final SearchCriteria PRICE_AND_RATING = new SearchCriteria("Boston", List.of(MINIMUM_RATING, PRICE_LIMIT));

    @Autowired
    private SearchOrchestrator orchestrator;

    @Test
    void normalExecutionUsesExistingFilteringAndStableHotelOrder() {
        SearchExecutionResult result = orchestrator.executeSearch(PRICE_AND_RATING, ExperimentContext.NO_FAILURE);

        assertIds(result, "boston-01", "boston-02", "boston-04", "boston-07", "boston-08", "boston-10");
        assertEquals(orchestrator.search(PRICE_AND_RATING), result.candidates());
        assertFalse(result.dependencyOutcomes().hasFailures());
        assertThrows(UnsupportedOperationException.class, result.candidates()::clear);
    }

    @Test
    void completeRatingsFailureDefersRatingConstraintUntilTheNextAttempt() {
        SearchExecutionResult first = execute(PRICE_AND_RATING, "RATINGS_TEMPORARY", 1);
        SearchExecutionResult second = execute(PRICE_AND_RATING, "RATINGS_TEMPORARY", 2);

        assertIds(first, "boston-01", "boston-02", "boston-03", "boston-04", "boston-07", "boston-08", "boston-09", "boston-10");
        assertTrue(first.candidates().stream().allMatch(hotel -> hotel.guestRating() == null));
        assertEquals(FAILURE, first.dependencyOutcomes().attributes().orElseThrow().ratings().status());
        assertFalse(first.hasCriticalFailure());
        assertEquals(orchestrator.executeSearch(PRICE_AND_RATING, ExperimentContext.NO_FAILURE), second);
        assertEquals(new BigDecimal("4.1"), second.candidates().getFirst().guestRating());
        assertEquals(first, execute(PRICE_AND_RATING, "RATINGS_TEMPORARY", 1));
    }

    @Test
    void partialRatingsFailurePreservesOtherValuesAndExcludesKnownRatingViolations() {
        SearchExecutionResult result = execute(PRICE_AND_RATING, "RATINGS_PARTIAL_TEMPORARY", 1);

        assertIds(result, "boston-01", "boston-02", "boston-03", "boston-04", "boston-07", "boston-08", "boston-10");
        assertEquals(new Hotel("boston-01", "Lantern Quay Inn", "Boston", new BigDecimal("119"), null,
                true, true, false, false), result.candidates().getFirst());
        assertEquals(new BigDecimal("4.8"), result.candidates().get(1).guestRating());
        assertNull(result.candidates().get(2).guestRating());
        DependencyResult<BigDecimal> ratings = result.dependencyOutcomes().attributes().orElseThrow().ratings();
        assertEquals(PARTIAL_FAILURE, ratings.status());
        assertEquals(Set.of("boston-01", "boston-03"), ratings.unavailableHotelIds());
    }

    @Test
    void simultaneousFailuresDeferMultipleConstraintsForTheSameHotel() {
        Constraint noParking = new Constraint(ConstraintField.PARKING, ComparisonOperator.EQ, new BooleanValue(false));
        SearchCriteria criteria = new SearchCriteria("Boston", List.of(MINIMUM_RATING, noParking, PRICE_LIMIT));
        SearchExecutionResult first = execute(criteria, "MULTIPLE_DEPENDENCIES_PARTIAL_RECOVERY", 1);

        assertIds(first, "boston-02", "boston-03", "boston-09");
        assertEquals(new Hotel("boston-02", "Lantern Quay House", "Boston", new BigDecimal("142.5"), null,
                null, null, null, false), first.candidates().getFirst());
        AttributeOutcomes attributes = first.dependencyOutcomes().attributes().orElseThrow();
        assertEquals(FAILURE, attributes.ratings().status());
        assertEquals(PARTIAL_FAILURE, attributes.amenities().status());
        assertEquals(Set.of("boston-02"), attributes.amenities().unavailableHotelIds());
        assertIds(execute(criteria, "MULTIPLE_DEPENDENCIES_PARTIAL_RECOVERY", 2), "boston-03", "boston-09");
    }

    @Test
    void cityOnlySearchKeepsEveryCandidateThroughPersistentRatingsFailure() {
        SearchCriteria criteria = new SearchCriteria("Boston", List.of());
        SearchExecutionResult healthy = orchestrator.executeSearch(criteria, ExperimentContext.NO_FAILURE);
        SearchExecutionResult first = execute(criteria, "RATINGS_PERSISTENT", 1);

        assertEquals(healthy.candidates().stream().map(Hotel::id).toList(), first.candidates().stream().map(Hotel::id).toList());
        assertTrue(first.candidates().stream().allMatch(hotel -> hotel.guestRating() == null));
        assertEquals(FAILURE, first.dependencyOutcomes().attributes().orElseThrow().ratings().status());
        assertEquals(first, execute(criteria, "RATINGS_PERSISTENT", 2));
    }

    @Test
    void preservesAnUnrelatedDependencyFailureWhenAffectedHotelsAreFilteredOut() {
        SearchCriteria criteria = new SearchCriteria("Boston", List.of(priceBelow("119")));
        SearchExecutionResult result = execute(criteria, "RATINGS_PARTIAL_TEMPORARY", 1);

        assertIds(result, "boston-07", "boston-08");
        assertEquals(orchestrator.search(criteria), result.candidates());
        assertTrue(result.dependencyOutcomes().hasFailures());
        assertEquals(Set.of("boston-01", "boston-03"),
                result.dependencyOutcomes().attributes().orElseThrow().ratings().unavailableHotelIds());
    }

    @Test
    void preservesExecutedFailureWhenNoCandidateMeetsAnAvailableConstraint() {
        SearchExecutionResult result = execute(new SearchCriteria("Boston", List.of(priceBelow("0"))), "RATINGS_TEMPORARY", 1);

        assertTrue(result.candidates().isEmpty());
        assertTrue(result.dependencyOutcomes().hasFailures());
        DependencyResult<BigDecimal> ratings = result.dependencyOutcomes().attributes().orElseThrow().ratings();
        assertEquals(FAILURE, ratings.status());
        assertEquals(result.dependencyOutcomes().inventory().availableData().keySet(), ratings.unavailableHotelIds());
    }

    @Test
    void emptyInventorySkipsAttributeCallsAndReportsNoFailure() {
        SearchExecutionResult result = execute(new SearchCriteria("Unlisted City", List.of()), "RATINGS_TEMPORARY", 1);

        assertTrue(result.candidates().isEmpty());
        assertEquals(SUCCESS, result.dependencyOutcomes().inventory().status());
        assertTrue(result.dependencyOutcomes().attributes().isEmpty());
        assertFalse(result.dependencyOutcomes().hasFailures());
        assertFalse(result.hasCriticalFailure());
    }

    @Test
    void selectedFailureOutsideTheRequestedCityHasNoEffect() {
        SearchCriteria criteria = new SearchCriteria("Austin", List.of(MINIMUM_RATING));
        SearchExecutionResult result = execute(criteria, "RATINGS_PARTIAL_TEMPORARY", 1);

        assertEquals(orchestrator.executeSearch(criteria, ExperimentContext.NO_FAILURE), result);
        assertFalse(result.dependencyOutcomes().hasFailures());
    }

    private SearchExecutionResult execute(SearchCriteria criteria, String scenario, int attempt) {
        return orchestrator.executeSearch(criteria, new ExperimentContext(scenario, attempt));
    }

    private static Constraint priceBelow(String value) {
        return new Constraint(ConstraintField.NIGHTLY_PRICE, ComparisonOperator.LT, new NumericValue(new BigDecimal(value)));
    }

    private static void assertIds(SearchExecutionResult result, String... ids) {
        assertEquals(List.of(ids), result.candidates().stream().map(Hotel::id).toList());
    }
}
