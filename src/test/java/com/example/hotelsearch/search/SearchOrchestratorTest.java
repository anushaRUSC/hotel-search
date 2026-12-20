package com.example.hotelsearch.search;

import com.example.hotelsearch.model.ComparisonOperator;
import com.example.hotelsearch.model.Constraint;
import com.example.hotelsearch.model.Constraint.BooleanValue;
import com.example.hotelsearch.model.Constraint.NumericValue;
import com.example.hotelsearch.model.ConstraintField;
import com.example.hotelsearch.model.Hotel;
import com.example.hotelsearch.model.SearchCriteria;
import com.example.hotelsearch.service.AmenitiesService.Amenities;
import com.example.hotelsearch.service.InventoryService.InventoryHotel;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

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
        var observed = new Hotel("a", "Alpha", "Austin", null, new BigDecimal("4.00"), null, null, null, null);
        assertEquals(matches, numeric(ConstraintField.GUEST_RATING, operator, expected).matches(observed));
    }

    @Test
    void aggregatesEachServiceInStableOrderAndPreservesMissingFalseAndZero() {
        var first = new InventoryHotel("a", "Alpha", "Austin");
        var second = new InventoryHotel("b", "Beta", "Austin");
        var expectedIds = List.of("a", "b");
        var orchestrator = new SearchOrchestrator(city -> {
            assertEquals("Austin", city);
            return List.of(second, first);
        }, ids -> {
            assertEquals(expectedIds, ids);
            return Map.of("a", BigDecimal.ZERO);
        }, ids -> {
            assertEquals(expectedIds, ids);
            return Map.of("a", new BigDecimal("4.25"), "b", new BigDecimal("4.5"));
        }, ids -> {
            assertEquals(expectedIds, ids);
            return Map.of("a", new Amenities(false, true, null));
        }, ids -> {
            assertEquals(expectedIds, ids);
            return Map.of("a", false);
        });

        var all = orchestrator.search(new SearchCriteria("Austin", List.of()));
        assertEquals(expectedIds, all.stream().map(Hotel::id).toList());
        var alpha = all.getFirst();
        assertEquals(BigDecimal.ZERO, alpha.nightlyPrice());
        assertEquals(new BigDecimal("4.25"), alpha.guestRating());
        assertFalse(alpha.freeWifi());
        assertTrue(alpha.parking());
        assertNull(alpha.breakfast());
        assertFalse(alpha.freeCancellation());
        assertNull(all.getLast().nightlyPrice());
        assertNull(all.getLast().freeWifi());
        assertNull(all.getLast().freeCancellation());

        var zero = numeric(ConstraintField.NIGHTLY_PRICE, ComparisonOperator.EQ, "0.00");
        var noWifi = new Constraint("wifi", ConstraintField.FREE_WIFI, ComparisonOperator.EQ, new BooleanValue(false));
        var highRating = numeric(ConstraintField.GUEST_RATING, ComparisonOperator.GTE, "4.5");
        assertEquals(List.of(alpha), orchestrator.search(new SearchCriteria("Austin", List.of(zero))));
        assertEquals(List.of(alpha), orchestrator.search(new SearchCriteria("Austin", List.of(noWifi))));
        assertEquals(List.of(), orchestrator.search(new SearchCriteria("Austin", List.of(zero, highRating))));
    }

    private static Constraint numeric(ConstraintField field, ComparisonOperator operator, String value) {
        return new Constraint(field.apiName(), field, operator, new NumericValue(new BigDecimal(value)));
    }
}
