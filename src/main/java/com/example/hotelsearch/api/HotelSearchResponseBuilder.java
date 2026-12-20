package com.example.hotelsearch.api;

import com.example.hotelsearch.search.SearchExecutionResult;

import java.util.List;

final class HotelSearchResponseBuilder {
    private static final List<SearchWarning> DEPENDENCY_WARNINGS = List.of(
            new SearchWarning("DEPENDENCY_FAILURE", "Some hotel information could not be retrieved."));

    private HotelSearchResponseBuilder() {
    }

    static HotelSearchResponse build(SearchExecutionResult execution) {
        SearchStatus status = statusFor(execution);
        List<HotelResult> results = execution.candidates().stream()
                .map(hotel -> new HotelResult(hotel.id(), hotel.name(), hotel.city(), hotel.nightlyPrice(),
                        hotel.guestRating(), hotel.freeWifi(), hotel.parking(), hotel.breakfast(),
                        hotel.freeCancellation()))
                .toList();
        List<SearchWarning> warnings = status == SearchStatus.SUCCESS ? List.of() : DEPENDENCY_WARNINGS;
        return new HotelSearchResponse(status, results, warnings);
    }

    private static SearchStatus statusFor(SearchExecutionResult execution) {
        if (execution.hasCriticalFailure()) {
            return SearchStatus.FAILURE;
        }
        return execution.dependencyOutcomes().hasFailures() ? SearchStatus.PARTIAL_SUCCESS : SearchStatus.SUCCESS;
    }
}
