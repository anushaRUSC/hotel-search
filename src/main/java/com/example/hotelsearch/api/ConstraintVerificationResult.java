package com.example.hotelsearch.api;

import com.example.hotelsearch.verification.VerificationState;
import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.Objects;

@JsonInclude(JsonInclude.Include.ALWAYS)
public record ConstraintVerificationResult(int constraintIndex, VerificationState state) {
    public ConstraintVerificationResult {
        if (constraintIndex < 0) {
            throw new IllegalArgumentException("constraintIndex must be nonnegative");
        }
        Objects.requireNonNull(state, "state is required");
        if (state == VerificationState.VIOLATED) {
            throw new IllegalArgumentException("returned hotels cannot have a violated constraint");
        }
    }
}
