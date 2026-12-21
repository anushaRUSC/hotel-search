package com.example.hotelsearch.api;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.List;
import java.util.Objects;

@JsonInclude(JsonInclude.Include.ALWAYS)
public record ContractBSearchResponse(SearchStatus status, List<HotelResult> hotels, List<DependencyWarning> warnings)
        implements SearchResponse {
    public ContractBSearchResponse {
        Objects.requireNonNull(status, "status is required");
        hotels = List.copyOf(hotels);
        warnings = List.copyOf(warnings);
    }
}
