package com.example.hotelsearch.api;

import java.util.List;

public record HotelSearchRequest(String city, List<SearchConstraint> constraints) {
}
