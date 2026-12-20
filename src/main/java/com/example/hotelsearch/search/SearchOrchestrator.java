package com.example.hotelsearch.search;

import com.example.hotelsearch.fault.ExperimentContext;
import com.example.hotelsearch.model.ConstraintField;
import com.example.hotelsearch.model.Hotel;
import com.example.hotelsearch.model.SearchCriteria;
import com.example.hotelsearch.service.AmenitiesService;
import com.example.hotelsearch.service.AmenitiesService.Amenities;
import com.example.hotelsearch.service.CancellationService;
import com.example.hotelsearch.service.DependencyResult;
import com.example.hotelsearch.service.DependencyStatus;
import com.example.hotelsearch.service.InventoryService;
import com.example.hotelsearch.service.InventoryService.InventoryHotel;
import com.example.hotelsearch.service.PricingService;
import com.example.hotelsearch.service.RatingsService;

import java.math.BigDecimal;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

public class SearchOrchestrator {
    private static final Amenities MISSING_AMENITIES = new Amenities(null, null, null);

    private final InventoryService inventory;
    private final PricingService pricing;
    private final RatingsService ratings;
    private final AmenitiesService amenities;
    private final CancellationService cancellation;

    public SearchOrchestrator(InventoryService inventory, PricingService pricing, RatingsService ratings,
                              AmenitiesService amenities, CancellationService cancellation) {
        this.inventory = inventory;
        this.pricing = pricing;
        this.ratings = ratings;
        this.amenities = amenities;
        this.cancellation = cancellation;
    }

    public List<Hotel> search(SearchCriteria criteria) {
        var result = executeSearch(criteria, ExperimentContext.NO_FAILURE);
        if (result.dependencyOutcomes().hasFailures()) {
            throw new IllegalStateException("normal search encountered a dependency failure");
        }
        return result.candidates();
    }

    public SearchExecutionResult executeSearch(SearchCriteria criteria, ExperimentContext context) {
        var outcomes = executeDependencies(criteria.city(), context);
        if (outcomes.attributes().isEmpty()) {
            return new SearchExecutionResult(List.of(), outcomes);
        }
        var attributes = outcomes.attributes().orElseThrow();
        var prices = attributes.pricing().availableData();
        var guestRatings = attributes.ratings().availableData();
        var hotelAmenities = attributes.amenities().availableData();
        var cancellationOptions = attributes.cancellation().availableData();

        var candidates = outcomes.candidates().stream()
                .map(candidate -> {
                    String id = candidate.id();
                    var features = hotelAmenities.getOrDefault(id, MISSING_AMENITIES);
                    return new Hotel(id, candidate.name(), candidate.city(), prices.get(id), guestRatings.get(id),
                            features.freeWifi(), features.parking(), features.breakfast(), cancellationOptions.get(id));
                })
                .filter(hotel -> criteria.constraints().stream()
                        .noneMatch(constraint -> !constraint.matches(hotel)
                                && !attributes.isUnavailable(constraint.field(), hotel.id())))
                .toList();
        return new SearchExecutionResult(candidates, outcomes);
    }

    DependencyOutcomes executeDependencies(String city, ExperimentContext context) {
        var inventoryResult = inventory.findByCity(city, context);
        var candidates = inventoryResult.availableData().values().stream()
                .sorted(Comparator.comparing(InventoryHotel::id))
                .toList();
        if (candidates.isEmpty()) {
            return new DependencyOutcomes(inventoryResult, candidates, Optional.empty());
        }

        var ids = candidates.stream().map(InventoryHotel::id).toList();
        var attributes = new AttributeOutcomes(pricing.findNightlyPrices(ids, context), ratings.findGuestRatings(ids, context),
                amenities.findAmenities(ids, context), cancellation.findFreeCancellation(ids, context));
        return new DependencyOutcomes(inventoryResult, candidates, Optional.of(attributes));
    }

    public record DependencyOutcomes(DependencyResult<InventoryHotel> inventory, List<InventoryHotel> candidates,
                                     Optional<AttributeOutcomes> attributes) {
        public DependencyOutcomes {
            candidates = List.copyOf(candidates);
        }

        public List<DependencyResult<?>> results() {
            if (attributes.isEmpty()) {
                return List.of(inventory);
            }
            var observed = attributes.orElseThrow();
            return List.of(inventory, observed.pricing(), observed.ratings(), observed.amenities(), observed.cancellation());
        }

        public boolean hasFailures() {
            return results().stream().anyMatch(result -> result.status() != DependencyStatus.SUCCESS);
        }
    }

    public record AttributeOutcomes(DependencyResult<BigDecimal> pricing, DependencyResult<BigDecimal> ratings,
                                    DependencyResult<Amenities> amenities, DependencyResult<Boolean> cancellation) {
        boolean isUnavailable(ConstraintField field, String hotelId) {
            DependencyResult<?> outcome = switch (field) {
                case NIGHTLY_PRICE -> pricing;
                case GUEST_RATING -> ratings;
                case FREE_WIFI, PARKING, BREAKFAST -> amenities;
                case FREE_CANCELLATION -> cancellation;
            };
            return outcome.unavailableHotelIds().contains(hotelId);
        }
    }
}
