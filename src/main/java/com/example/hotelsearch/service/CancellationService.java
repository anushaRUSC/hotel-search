package com.example.hotelsearch.service;

import com.example.hotelsearch.fault.ExperimentContext;

import java.util.List;

public interface CancellationService {
    DependencyResult<Boolean> findFreeCancellation(List<String> hotelIds, ExperimentContext context);
}
