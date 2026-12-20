package com.example.hotelsearch.fault;

import java.util.Set;

public record FaultDecision(Set<String> affectedHotelIds) {
    public FaultDecision {
        affectedHotelIds = Set.copyOf(affectedHotelIds);
    }
}
