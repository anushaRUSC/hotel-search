package com.example.hotelsearch.search;

import com.example.hotelsearch.model.Hotel;
import com.example.hotelsearch.model.SearchCriteria;
import com.example.hotelsearch.service.AmenitiesService;
import com.example.hotelsearch.service.AmenitiesService.Amenities;
import com.example.hotelsearch.service.CancellationService;
import com.example.hotelsearch.service.InventoryService;
import com.example.hotelsearch.service.InventoryService.InventoryHotel;
import com.example.hotelsearch.service.PricingService;
import com.example.hotelsearch.service.RatingsService;

import java.util.Comparator;
import java.util.List;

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
        var candidates = inventory.findByCity(criteria.city()).stream()
                .sorted(Comparator.comparing(InventoryHotel::id))
                .toList();
        if (candidates.isEmpty()) {
            return List.of();
        }

        var ids = candidates.stream().map(InventoryHotel::id).toList();
        var prices = pricing.findNightlyPrices(ids);
        var guestRatings = ratings.findGuestRatings(ids);
        var hotelAmenities = amenities.findAmenities(ids);
        var cancellationOptions = cancellation.findFreeCancellation(ids);

        return candidates.stream()
                .map(candidate -> {
                    String id = candidate.id();
                    var features = hotelAmenities.getOrDefault(id, MISSING_AMENITIES);
                    return new Hotel(id, candidate.name(), candidate.city(), prices.get(id), guestRatings.get(id),
                            features.freeWifi(), features.parking(), features.breakfast(), cancellationOptions.get(id));
                })
                .filter(hotel -> criteria.constraints().stream().allMatch(constraint -> constraint.matches(hotel)))
                .toList();
    }
}
