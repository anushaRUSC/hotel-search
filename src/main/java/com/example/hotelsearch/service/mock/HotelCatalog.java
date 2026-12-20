package com.example.hotelsearch.service.mock;

import com.example.hotelsearch.service.AmenitiesService.Amenities;
import com.example.hotelsearch.service.InventoryService.InventoryHotel;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

final class HotelCatalog {
    private final Map<String, Entry> entries;

    HotelCatalog(ObjectMapper mapper) throws IOException {
        try (var input = HotelCatalog.class.getResourceAsStream("/hotels.json")) {
            if (input == null) {
                throw new IOException("Missing catalog resource: hotels.json");
            }
            var hotels = mapper.readValue(input, Entry[].class);
            var byId = new HashMap<String, Entry>();
            for (var hotel : hotels) {
                if (hotel.id() == null || hotel.id().isBlank() || hotel.name() == null || hotel.name().isBlank()
                        || hotel.city() == null || hotel.city().isBlank()) {
                    throw new IllegalArgumentException("Catalog hotels require an ID, name, and city");
                }
                if (byId.putIfAbsent(hotel.id(), hotel) != null) {
                    throw new IllegalArgumentException("Duplicate catalog hotel ID: " + hotel.id());
                }
            }
            entries = Map.copyOf(byId);
        }
    }

    boolean containsHotelId(String hotelId) {
        return entries.containsKey(hotelId);
    }

    List<InventoryHotel> findByCity(String city) {
        return entries.values().stream()
                .filter(hotel -> hotel.city().equalsIgnoreCase(city))
                .map(hotel -> new InventoryHotel(hotel.id(), hotel.name(), hotel.city()))
                .toList();
    }

    // Each projection omits absent values while retaining observed false and zero values.
    <T> Map<String, T> project(List<String> hotelIds, Function<Entry, T> field) {
        var results = new HashMap<String, T>();
        for (String id : hotelIds) {
            var hotel = entries.get(id);
            if (hotel != null) {
                var value = field.apply(hotel);
                if (value != null) {
                    results.put(id, value);
                }
            }
        }
        return Map.copyOf(results);
    }

    record Entry(String id, String name, String city, BigDecimal nightlyPrice, BigDecimal guestRating,
                 Amenities amenities, Boolean freeCancellation) {
    }
}
