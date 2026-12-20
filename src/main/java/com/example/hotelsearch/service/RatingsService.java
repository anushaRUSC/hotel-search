package com.example.hotelsearch.service;

import com.example.hotelsearch.fault.ExperimentContext;

import java.math.BigDecimal;
import java.util.List;

public interface RatingsService {
    DependencyResult<BigDecimal> findGuestRatings(List<String> hotelIds, ExperimentContext context);
}
