package com.example.hotelsearch.verification;

import com.example.hotelsearch.model.Constraint;
import com.example.hotelsearch.model.Hotel;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

public final class ConstraintVerificationEngine {
    public HotelVerificationResult verify(Hotel hotel, List<Constraint> constraints) {
        Objects.requireNonNull(hotel, "hotel is required");
        Objects.requireNonNull(constraints, "constraints are required");

        List<ConstraintVerification> verifications = new ArrayList<>(constraints.size());
        for (Constraint constraint : constraints) {
            verifications.add(new ConstraintVerification(constraint, stateFor(hotel, constraint)));
        }
        return new HotelVerificationResult(hotel.id(), verifications);
    }

    private static VerificationState stateFor(Hotel hotel, Constraint constraint) {
        if (!constraint.hasAvailableValue(hotel)) {
            return VerificationState.UNVERIFIED;
        }
        return constraint.matches(hotel) ? VerificationState.SATISFIED : VerificationState.VIOLATED;
    }
}
