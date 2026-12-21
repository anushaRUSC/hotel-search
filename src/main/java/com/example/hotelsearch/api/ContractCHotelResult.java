package com.example.hotelsearch.api;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonUnwrapped;

import java.util.List;
import java.util.Objects;

@JsonInclude(JsonInclude.Include.ALWAYS)
public record ContractCHotelResult(@JsonUnwrapped HotelResult hotel,
                                  List<ConstraintVerificationResult> constraintVerifications) {
    public ContractCHotelResult {
        Objects.requireNonNull(hotel, "hotel is required");
        constraintVerifications = List.copyOf(constraintVerifications);
    }
}
