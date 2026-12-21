package com.example.hotelsearch.api;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.List;

@JsonInclude(JsonInclude.Include.ALWAYS)
public record HotelSearchResponse(SearchStatus status, List<HotelResult> hotels, List<SearchWarning> warnings)
        implements SearchResponse {
    public HotelSearchResponse {
        hotels = List.copyOf(hotels);
        warnings = List.copyOf(warnings);
    }
}
