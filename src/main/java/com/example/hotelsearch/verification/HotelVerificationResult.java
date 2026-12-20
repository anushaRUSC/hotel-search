package com.example.hotelsearch.verification;

import com.example.hotelsearch.model.Hotel;

import java.util.List;
import java.util.Objects;

public record HotelVerificationResult(Hotel hotel, List<ConstraintVerification> constraintVerifications) {
    public HotelVerificationResult {
        Objects.requireNonNull(hotel, "hotel is required");
        constraintVerifications = List.copyOf(constraintVerifications);
    }

    public String hotelId() {
        return hotel.id();
    }
}
