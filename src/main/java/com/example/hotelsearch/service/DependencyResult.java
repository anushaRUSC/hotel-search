package com.example.hotelsearch.service;

import com.example.hotelsearch.fault.DependencyService;

import java.util.Collections;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

public record DependencyResult<T>(DependencyService service, Map<String, T> availableData,
                                  Set<String> unavailableHotelIds) {
    public DependencyResult {
        Objects.requireNonNull(service, "dependency service is required");
        availableData = Map.copyOf(availableData);
        unavailableHotelIds = Set.copyOf(unavailableHotelIds);
        if (!Collections.disjoint(availableData.keySet(), unavailableHotelIds)) {
            throw new IllegalArgumentException("available and unavailable hotel IDs must be disjoint");
        }
    }

    public DependencyStatus status() {
        if (unavailableHotelIds.isEmpty()) {
            return DependencyStatus.SUCCESS;
        }
        return availableData.isEmpty() ? DependencyStatus.FAILURE : DependencyStatus.PARTIAL_FAILURE;
    }
}
