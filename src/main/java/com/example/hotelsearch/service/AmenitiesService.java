package com.example.hotelsearch.service;

import com.example.hotelsearch.fault.ExperimentContext;

import java.util.List;

public interface AmenitiesService {
    DependencyResult<Amenities> findAmenities(List<String> hotelIds, ExperimentContext context);

    record Amenities(Boolean freeWifi, Boolean parking, Boolean breakfast) {
    }
}
