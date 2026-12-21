package com.example.hotelsearch.api;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.List;
import java.util.Objects;

@JsonInclude(JsonInclude.Include.ALWAYS)
public record ContractCSearchResponse(SearchStatus status, List<ContractCHotelResult> hotels, List<DependencyWarning> warnings)
        implements SearchResponse {
    public ContractCSearchResponse {
        Objects.requireNonNull(status, "status is required");
        hotels = List.copyOf(hotels);
        warnings = List.copyOf(warnings);
    }
}
