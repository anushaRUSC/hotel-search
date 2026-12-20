package com.example.hotelsearch.search;

import com.example.hotelsearch.model.Hotel;
import com.example.hotelsearch.search.SearchOrchestrator.DependencyOutcomes;
import com.example.hotelsearch.service.DependencyStatus;
import com.example.hotelsearch.verification.HotelVerificationResult;

import java.util.List;

public record SearchExecutionResult(List<HotelVerificationResult> eligibleHotels, DependencyOutcomes dependencyOutcomes) {
    public SearchExecutionResult {
        eligibleHotels = List.copyOf(eligibleHotels);
    }

    public List<Hotel> candidates() {
        return eligibleHotels.stream().map(HotelVerificationResult::hotel).toList();
    }

    public boolean hasCriticalFailure() {
        return dependencyOutcomes.inventory().status() == DependencyStatus.FAILURE;
    }
}
