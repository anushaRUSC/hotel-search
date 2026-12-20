package com.example.hotelsearch.service;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

public interface PricingService {
    Map<String, BigDecimal> findNightlyPrices(List<String> hotelIds);
}
