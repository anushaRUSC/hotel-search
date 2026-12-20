package com.example.hotelsearch.api;

import com.example.hotelsearch.fault.DependencyService;
import com.example.hotelsearch.model.Hotel;
import com.example.hotelsearch.search.SearchExecutionResult;
import com.example.hotelsearch.search.SearchOrchestrator.DependencyOutcomes;
import com.example.hotelsearch.service.DependencyResult;
import com.example.hotelsearch.service.InventoryService.InventoryHotel;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static java.util.stream.Collectors.toUnmodifiableMap;

import static org.junit.jupiter.api.Assertions.assertEquals;

class HotelSearchResponseBuilderTest {
    @Test
    void buildsASuccessEnvelopeWithEmptyLists() {
        assertEquals(new HotelSearchResponse(SearchStatus.SUCCESS, List.of(), List.of()),
                HotelSearchResponseBuilder.build(withInventory(List.of(), Set.of())));
    }

    @Test
    void mapsDomainValuesToThePublicHotel() {
        Hotel hotel = new Hotel("a", "Alpha", "Austin", BigDecimal.ZERO, null, null, false, true, null);
        HotelResult result = new HotelResult("a", "Alpha", "Austin", BigDecimal.ZERO, null, null, false, true, null);
        assertEquals(new HotelSearchResponse(SearchStatus.SUCCESS, List.of(result), List.of()),
                HotelSearchResponseBuilder.build(withInventory(List.of(hotel), Set.of())));
    }

    @Test
    void mapsCriticalInventoryFailureToFailureWithOneGenericWarning() {
        assertEquals(new HotelSearchResponse(SearchStatus.FAILURE, List.of(),
                        List.of(new SearchWarning("DEPENDENCY_FAILURE", "Some hotel information could not be retrieved."))),
                HotelSearchResponseBuilder.build(withInventory(List.of(), Set.of("a"))));
    }

    private static SearchExecutionResult withInventory(List<Hotel> hotels, Set<String> unavailableIds) {
        List<InventoryHotel> candidates = hotels.stream()
                .map(hotel -> new InventoryHotel(hotel.id(), hotel.name(), hotel.city()))
                .toList();
        DependencyResult<InventoryHotel> inventory = new DependencyResult<>(DependencyService.INVENTORY,
                candidates.stream().collect(toUnmodifiableMap(InventoryHotel::id, hotel -> hotel)), unavailableIds);
        return new SearchExecutionResult(hotels, new DependencyOutcomes(inventory, candidates, Optional.empty()));
    }
}
