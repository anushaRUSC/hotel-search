package com.example.hotelsearch.api;

import com.example.hotelsearch.fault.DependencyService;
import com.example.hotelsearch.model.ComparisonOperator;
import com.example.hotelsearch.model.Constraint;
import com.example.hotelsearch.model.Constraint.BooleanValue;
import com.example.hotelsearch.model.ConstraintField;
import com.example.hotelsearch.model.Hotel;
import com.example.hotelsearch.search.SearchExecutionResult;
import com.example.hotelsearch.search.SearchOrchestrator.DependencyOutcomes;
import com.example.hotelsearch.service.DependencyResult;
import com.example.hotelsearch.service.InventoryService.InventoryHotel;
import com.example.hotelsearch.verification.ConstraintVerification;
import com.example.hotelsearch.verification.HotelVerificationResult;
import com.example.hotelsearch.verification.VerificationState;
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
        Constraint parking = new Constraint(ConstraintField.PARKING, ComparisonOperator.EQ, new BooleanValue(false));
        HotelVerificationResult verification = new HotelVerificationResult(hotel,
                List.of(new ConstraintVerification(parking, VerificationState.SATISFIED)));
        HotelResult result = new HotelResult("a", "Alpha", "Austin", BigDecimal.ZERO, null, null, false, true, null);
        assertEquals(new HotelSearchResponse(SearchStatus.SUCCESS, List.of(result), List.of()),
                HotelSearchResponseBuilder.build(withInventory(List.of(verification), Set.of())));
    }

    @Test
    void mapsCriticalInventoryFailureToFailureWithOneGenericWarning() {
        assertEquals(new HotelSearchResponse(SearchStatus.FAILURE, List.of(),
                        List.of(new SearchWarning("DEPENDENCY_FAILURE", "Some hotel information could not be retrieved."))),
                HotelSearchResponseBuilder.build(withInventory(List.of(), Set.of("a"))));
    }

    private static SearchExecutionResult withInventory(List<HotelVerificationResult> eligibleHotels, Set<String> unavailableIds) {
        List<InventoryHotel> candidates = eligibleHotels.stream()
                .map(HotelVerificationResult::hotel)
                .map(hotel -> new InventoryHotel(hotel.id(), hotel.name(), hotel.city()))
                .toList();
        DependencyResult<InventoryHotel> inventory = new DependencyResult<>(DependencyService.INVENTORY,
                candidates.stream().collect(toUnmodifiableMap(InventoryHotel::id, hotel -> hotel)), unavailableIds);
        return new SearchExecutionResult(eligibleHotels, new DependencyOutcomes(inventory, candidates, Optional.empty()));
    }
}
