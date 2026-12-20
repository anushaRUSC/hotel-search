package com.example.hotelsearch.service;

import java.util.List;
import java.util.Map;

public interface AmenitiesService {
    Map<String, Amenities> findAmenities(List<String> hotelIds);

    record Amenities(Boolean freeWifi, Boolean parking, Boolean breakfast) {
    }
}
