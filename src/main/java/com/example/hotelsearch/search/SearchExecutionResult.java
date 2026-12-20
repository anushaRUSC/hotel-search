package com.example.hotelsearch.search;

import com.example.hotelsearch.model.Hotel;
import com.example.hotelsearch.search.SearchOrchestrator.DependencyOutcomes;
import com.example.hotelsearch.service.DependencyStatus;

import java.util.List;

public record SearchExecutionResult(List<Hotel> candidates, DependencyOutcomes dependencyOutcomes) {
    public SearchExecutionResult {
        candidates = List.copyOf(candidates);
    }

    public boolean hasCriticalFailure() {
        return dependencyOutcomes.inventory().status() == DependencyStatus.FAILURE;
    }
}
