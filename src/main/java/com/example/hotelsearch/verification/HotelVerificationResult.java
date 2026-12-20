package com.example.hotelsearch.verification;

import java.util.List;

public record HotelVerificationResult(String hotelId, List<ConstraintVerification> constraintVerifications) {
    public HotelVerificationResult {
        constraintVerifications = List.copyOf(constraintVerifications);
    }
}
