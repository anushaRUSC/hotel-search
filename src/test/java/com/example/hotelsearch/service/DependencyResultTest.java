package com.example.hotelsearch.service;

import com.example.hotelsearch.fault.DependencyService;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class DependencyResultTest {
    @Test
    void derivesStatusFromReturnedDataAndInjectedUnavailability() {
        assertEquals(DependencyStatus.SUCCESS, new DependencyResult<>(DependencyService.RATINGS, Map.of(), Set.of()).status());
        assertEquals(DependencyStatus.SUCCESS, new DependencyResult<>(DependencyService.RATINGS,
                Map.of("a", BigDecimal.ZERO), Set.of()).status());
        assertEquals(DependencyStatus.PARTIAL_FAILURE, new DependencyResult<>(DependencyService.RATINGS,
                Map.of("a", BigDecimal.ZERO), Set.of("b")).status());
        assertEquals(DependencyStatus.FAILURE, new DependencyResult<>(DependencyService.RATINGS,
                Map.of(), Set.of("a", "b")).status());
    }

    @Test
    void resultOwnsImmutableCopiesAndRetainsFalseAndZero() {
        Map<String, Boolean> available = new HashMap<>(Map.of("a", false));
        Set<String> unavailable = new HashSet<>(Set.of("b"));
        DependencyResult<Boolean> result = new DependencyResult<>(DependencyService.CANCELLATION, available, unavailable);
        available.clear();
        unavailable.clear();
        assertEquals(Map.of("a", false), result.availableData());
        assertEquals(Set.of("b"), result.unavailableHotelIds());
        assertThrows(UnsupportedOperationException.class, () -> result.availableData().put("b", true));
        assertThrows(UnsupportedOperationException.class, () -> result.unavailableHotelIds().add("c"));
        assertEquals(Map.of("a", BigDecimal.ZERO), new DependencyResult<>(DependencyService.PRICING,
                Map.of("a", BigDecimal.ZERO), Set.of("b")).availableData());
    }

    @Test
    void rejectsOverlappingIdsAndNullPlaceholders() {
        assertThrows(IllegalArgumentException.class, () -> new DependencyResult<>(DependencyService.RATINGS,
                Map.of("a", BigDecimal.ONE), Set.of("a")));
        Map<String, BigDecimal> placeholders = new HashMap<>();
        placeholders.put("b", null);
        assertThrows(NullPointerException.class, () -> new DependencyResult<>(DependencyService.RATINGS, placeholders, Set.of()));
    }
}
