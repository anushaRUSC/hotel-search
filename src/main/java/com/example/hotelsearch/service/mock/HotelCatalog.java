package com.example.hotelsearch.service.mock;

import com.example.hotelsearch.service.AmenitiesService.Amenities;
import com.example.hotelsearch.service.InventoryService.InventoryHotel;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Function;

final class HotelCatalog {
    private final Map<String, Entry> entries;
    private final Map<String, List<String>> hotelIdsByCity;

    HotelCatalog(ObjectMapper mapper) throws IOException {
        try (InputStream input = HotelCatalog.class.getResourceAsStream("/hotels.json")) {
            if (input == null) {
                throw new IOException("Missing catalog resource: hotels.json");
            }
            Entry[] hotels = mapper.readValue(input, Entry[].class);
            Map<String, Entry> byId = new HashMap<>();
            Map<String, List<String>> byCity = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
            for (Entry hotel : hotels) {
                if (hotel.id() == null || hotel.id().isBlank() || hotel.name() == null || hotel.name().isBlank()
                        || hotel.city() == null || hotel.city().isBlank()) {
                    throw new IllegalArgumentException("Catalog hotels require an ID, name, and city");
                }
                if (byId.putIfAbsent(hotel.id(), hotel) != null) {
                    throw new IllegalArgumentException("Duplicate catalog hotel ID: " + hotel.id());
                }
                byCity.computeIfAbsent(hotel.city(), city -> new ArrayList<>()).add(hotel.id());
            }
            entries = Map.copyOf(byId);
            byCity.replaceAll((city, ids) -> List.copyOf(ids));
            hotelIdsByCity = Collections.unmodifiableMap(byCity);
        }
    }

    boolean containsHotelId(String hotelId) {
        return entries.containsKey(hotelId);
    }

    List<String> findHotelIdsByCity(String city) {
        return city == null ? List.of() : hotelIdsByCity.getOrDefault(city, List.of());
    }

    // Each projection omits absent values while retaining observed false and zero values.
    <T> Map<String, T> project(List<String> hotelIds, Function<Entry, T> field) {
        Map<String, T> results = new HashMap<>();
        for (String id : hotelIds) {
            Entry hotel = entries.get(id);
            if (hotel != null) {
                T value = field.apply(hotel);
                if (value != null) {
                    results.put(id, value);
                }
            }
        }
        return Map.copyOf(results);
    }

    record Entry(String id, String name, String city, BigDecimal nightlyPrice, BigDecimal guestRating,
                 Amenities amenities, Boolean freeCancellation) {
        InventoryHotel inventoryHotel() {
            return new InventoryHotel(id, name, city);
        }
    }
}
