package com.example.hotelsearch.service;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

public interface RatingsService {
    Map<String, BigDecimal> findGuestRatings(List<String> hotelIds);
}
