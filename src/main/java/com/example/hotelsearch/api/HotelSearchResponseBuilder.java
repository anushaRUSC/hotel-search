package com.example.hotelsearch.api;

import com.example.hotelsearch.model.Hotel;

import java.util.List;

final class HotelSearchResponseBuilder {
    private HotelSearchResponseBuilder() {
    }

    static HotelSearchResponse success(List<Hotel> hotels) {
        var results = hotels.stream()
                .map(hotel -> new HotelResult(hotel.id(), hotel.name(), hotel.city(), hotel.nightlyPrice(),
                        hotel.guestRating(), hotel.freeWifi(), hotel.parking(), hotel.breakfast(),
                        hotel.freeCancellation()))
                .toList();
        return new HotelSearchResponse(SearchStatus.SUCCESS, results, List.of());
    }
}
