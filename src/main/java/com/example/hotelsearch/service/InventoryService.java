package com.example.hotelsearch.service;

import com.example.hotelsearch.fault.ExperimentContext;

public interface InventoryService {
    DependencyResult<InventoryHotel> findByCity(String city, ExperimentContext context);

    record InventoryHotel(String id, String name, String city) {
    }
}
