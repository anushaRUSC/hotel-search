package com.example.hotelsearch.service;

import java.util.List;

public interface InventoryService {
    List<InventoryHotel> findByCity(String city);

    record InventoryHotel(String id, String name, String city) {
    }
}
