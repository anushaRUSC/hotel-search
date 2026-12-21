package com.example.hotelsearch.api;

import com.example.hotelsearch.fault.DependencyService;
import com.example.hotelsearch.model.ConstraintField;
import com.example.hotelsearch.model.Hotel;
import com.example.hotelsearch.search.SearchExecutionResult;
import com.example.hotelsearch.service.DependencyResult;
import com.example.hotelsearch.service.DependencyStatus;
import com.example.hotelsearch.verification.ConstraintVerification;
import com.example.hotelsearch.verification.HotelVerificationResult;

import java.util.ArrayList;
import java.util.List;

final class HotelSearchResponseBuilder {
    private static final SearchWarning DEPENDENCY_FAILURE =
            new SearchWarning("DEPENDENCY_FAILURE", "Some hotel information could not be retrieved.");

    private HotelSearchResponseBuilder() {
    }

    static SearchResponse build(SearchExecutionResult execution, ApiContract contract) {
        return switch (contract) {
            case A -> build(execution);
            case B -> buildContractB(execution);
            case C -> buildContractC(execution);
        };
    }

    static HotelSearchResponse build(SearchExecutionResult execution) {
        SearchStatus status = statusFor(execution);
        List<SearchWarning> warnings = status == SearchStatus.SUCCESS ? List.of() : List.of(DEPENDENCY_FAILURE);
        return new HotelSearchResponse(status, hotelResults(execution), warnings);
    }

    static ContractBSearchResponse buildContractB(SearchExecutionResult execution) {
        return new ContractBSearchResponse(statusFor(execution), hotelResults(execution), dependencyWarnings(execution));
    }

    static ContractCSearchResponse buildContractC(SearchExecutionResult execution) {
        List<ContractCHotelResult> hotels = new ArrayList<>(execution.eligibleHotels().size());
        for (HotelVerificationResult verifiedHotel : execution.eligibleHotels()) {
            List<ConstraintVerification> verifications = verifiedHotel.constraintVerifications();
            List<ConstraintVerificationResult> results = new ArrayList<>(verifications.size());
            for (int index = 0; index < verifications.size(); index++) {
                results.add(new ConstraintVerificationResult(index, verifications.get(index).state()));
            }
            hotels.add(new ContractCHotelResult(toHotelResult(verifiedHotel.hotel()), results));
        }
        return new ContractCSearchResponse(statusFor(execution), hotels, dependencyWarnings(execution));
    }

    private static List<HotelResult> hotelResults(SearchExecutionResult execution) {
        return execution.eligibleHotels().stream()
                .map(HotelVerificationResult::hotel)
                .map(HotelSearchResponseBuilder::toHotelResult)
                .toList();
    }

    private static HotelResult toHotelResult(Hotel hotel) {
        return new HotelResult(hotel.id(), hotel.name(), hotel.city(), hotel.nightlyPrice(), hotel.guestRating(),
                hotel.freeWifi(), hotel.parking(), hotel.breakfast(), hotel.freeCancellation());
    }

    private static List<DependencyWarning> dependencyWarnings(SearchExecutionResult execution) {
        List<DependencyWarning> warnings = new ArrayList<>();
        for (DependencyResult<?> result : execution.dependencyOutcomes().results()) {
            if (result.status() != DependencyStatus.SUCCESS) {
                List<String> affectedHotelIds = execution.eligibleHotels().stream()
                        .map(HotelVerificationResult::hotelId)
                        .filter(result.unavailableHotelIds()::contains)
                        .toList();
                warnings.add(new DependencyWarning(DEPENDENCY_FAILURE, result.service(), affectedFields(result.service()),
                        affectedHotelIds));
            }
        }
        return warnings;
    }

    private static List<String> affectedFields(DependencyService service) {
        return switch (service) {
            case INVENTORY -> List.of("id", "name", "city");
            case PRICING -> List.of(ConstraintField.NIGHTLY_PRICE.apiName());
            case RATINGS -> List.of(ConstraintField.GUEST_RATING.apiName());
            case AMENITIES -> List.of(ConstraintField.FREE_WIFI.apiName(), ConstraintField.PARKING.apiName(),
                    ConstraintField.BREAKFAST.apiName());
            case CANCELLATION -> List.of(ConstraintField.FREE_CANCELLATION.apiName());
        };
    }

    private static SearchStatus statusFor(SearchExecutionResult execution) {
        if (execution.hasCriticalFailure()) {
            return SearchStatus.FAILURE;
        }
        return execution.dependencyOutcomes().hasFailures() ? SearchStatus.PARTIAL_SUCCESS : SearchStatus.SUCCESS;
    }
}
