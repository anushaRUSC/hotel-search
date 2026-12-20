package com.example.hotelsearch.api;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.math.BigDecimal;

@JsonInclude(JsonInclude.Include.ALWAYS)
public record HotelResult(String id, String name, String city, BigDecimal nightlyPrice, BigDecimal guestRating,
                          Boolean freeWifi, Boolean parking, Boolean breakfast, Boolean freeCancellation) {
}
