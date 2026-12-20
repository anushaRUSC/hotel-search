package com.example.hotelsearch.model;

import java.math.BigDecimal;

public record Hotel(String id, String name, String city, BigDecimal nightlyPrice, BigDecimal guestRating,
                    Boolean freeWifi, Boolean parking, Boolean breakfast, Boolean freeCancellation) {
}
