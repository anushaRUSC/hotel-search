package com.example.hotelsearch.service;

import java.util.List;
import java.util.Map;

public interface CancellationService {
    Map<String, Boolean> findFreeCancellation(List<String> hotelIds);
}
