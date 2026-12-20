package com.example.hotelsearch.service;

import com.example.hotelsearch.fault.ExperimentContext;

import java.math.BigDecimal;
import java.util.List;

public interface PricingService {
    DependencyResult<BigDecimal> findNightlyPrices(List<String> hotelIds, ExperimentContext context);
}
