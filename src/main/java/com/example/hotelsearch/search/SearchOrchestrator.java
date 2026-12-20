package com.example.hotelsearch.search;

import com.example.hotelsearch.fault.ExperimentContext;
import com.example.hotelsearch.model.Constraint;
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
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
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
        SearchExecutionResult result = executeSearch(criteria, ExperimentContext.NO_FAILURE);
        if (result.dependencyOutcomes().hasFailures()) {
            throw new IllegalStateException("normal search encountered a dependency failure");
        }
        return result.candidates();
    }

    public SearchExecutionResult executeSearch(SearchCriteria criteria, ExperimentContext context) {
        // Fetch attributes and record failures by hotel ID.
        DependencyOutcomes dependencyOutcomes = executeDependencies(criteria.city(), context);
        if (dependencyOutcomes.attributes().isEmpty()) {
            // Inventory returned no candidates, so the attribute services were skipped.
            return new SearchExecutionResult(List.of(), dependencyOutcomes);
        }

        // The early return above handles searches where the attribute services never ran.
        AttributeOutcomes attributeOutcomes = dependencyOutcomes.attributes().orElseThrow();

        // Join the available attributes to each inventory hotel by ID, leaving unavailable fields null.
        List<Hotel> assembledHotels = assembleHotels(dependencyOutcomes.candidates(), attributeOutcomes);

        // Apply constraints in request order. If a dependency failure blocks a check for a hotel,
        // keep that hotel eligible and continue checking its remaining constraints.
        // Example Boston request with guestRating >= 4 followed by nightlyPrice < 200.
        // On attempt 1 of RATINGS_PARTIAL_TEMPORARY, Ratings fails for boston-03 and its rating is null.
        // boston-03 stays eligible through the rating check. Its $165 nightly price passes the second
        // constraint, so eligibleHotels includes boston-03 with a null guestRating.
        List<Hotel> eligibleHotels = filterEligibleHotels(assembledHotels, criteria.constraints(), attributeOutcomes);
        // Response status and warnings use the original dependency outcomes even if filtering leaves no hotels.
        return new SearchExecutionResult(eligibleHotels, dependencyOutcomes);
    }

    private static List<Hotel> assembleHotels(List<InventoryHotel> inventoryCandidates, AttributeOutcomes attributeOutcomes) {
        Map<String, BigDecimal> nightlyPricesByHotelId = attributeOutcomes.pricing().availableData();
        Map<String, BigDecimal> guestRatingsByHotelId = attributeOutcomes.ratings().availableData();
        Map<String, Amenities> amenitiesByHotelId = attributeOutcomes.amenities().availableData();
        Map<String, Boolean> freeCancellationByHotelId = attributeOutcomes.cancellation().availableData();

        List<Hotel> assembledHotels = new ArrayList<>(inventoryCandidates.size());
        for (InventoryHotel inventoryHotel : inventoryCandidates) {
            String hotelId = inventoryHotel.id();
            // Missing entries become null fields. The dependency outcomes record which lookups failed.
            Amenities amenitiesForHotel = amenitiesByHotelId.getOrDefault(hotelId, MISSING_AMENITIES);
            assembledHotels.add(new Hotel(hotelId, inventoryHotel.name(), inventoryHotel.city(),
                    nightlyPricesByHotelId.get(hotelId), guestRatingsByHotelId.get(hotelId), amenitiesForHotel.freeWifi(),
                    amenitiesForHotel.parking(), amenitiesForHotel.breakfast(), freeCancellationByHotelId.get(hotelId)));
        }
        return assembledHotels;
    }

    private static List<Hotel> filterEligibleHotels(List<Hotel> assembledHotels, List<Constraint> constraints,
                                                   AttributeOutcomes attributeOutcomes) {
        List<Hotel> remainingHotels = assembledHotels;
        // Each constraint starts with the previous pass's survivors in hotel ID order.
        for (Constraint constraint : constraints) {
            List<Hotel> eligibleAfterConstraint = new ArrayList<>();
            for (Hotel hotel : remainingHotels) {
                boolean matchesConstraint = constraint.matches(hotel);
                // Keep this hotel for the next constraint if a dependency failure made this field unavailable.
                // A naturally missing value still fails the constraint.
                if (matchesConstraint || attributeOutcomes.isUnavailable(constraint.field(), hotel.id())) {
                    eligibleAfterConstraint.add(hotel);
                }
            }
            remainingHotels = eligibleAfterConstraint;
        }
        return remainingHotels;
    }

    DependencyOutcomes executeDependencies(String city, ExperimentContext context) {
        // Inventory finds candidates by city.
        DependencyResult<InventoryHotel> inventoryResult = inventory.findByCity(city, context);
        List<InventoryHotel> candidates = inventoryResult.availableData().values().stream()
                .sorted(Comparator.comparing(InventoryHotel::id))
                .toList();
        if (candidates.isEmpty()) {
            // Keep Inventory's outcome and skip attribute lookups when it returns no candidates.
            return new DependencyOutcomes(inventoryResult, candidates, Optional.empty());
        }

        List<String> ids = candidates.stream().map(InventoryHotel::id).toList();
        // All four attribute services receive the same candidate IDs and experiment context.
        AttributeOutcomes attributes = new AttributeOutcomes(
                pricing.findNightlyPrices(ids, context), ratings.findGuestRatings(ids, context),
                amenities.findAmenities(ids, context), cancellation.findFreeCancellation(ids, context));
        // Keep each dependency's result so filtering can use the data and check which lookups failed.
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
            AttributeOutcomes observed = attributes.orElseThrow();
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
