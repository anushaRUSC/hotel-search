package com.example.hotelsearch.api;

import com.example.hotelsearch.fault.DependencyService;
import com.example.hotelsearch.verification.VerificationState;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ApiContractResponseSerializationTest {
    private static final SearchWarning GENERIC_WARNING = new SearchWarning(
            "DEPENDENCY_FAILURE", "Some hotel information could not be retrieved.");
    private static final HotelResult HOTEL = new HotelResult("boston-01", "Lantern Quay Inn", "Boston",
            BigDecimal.ZERO, null, true, false, null, false);
    private static final DependencyWarning RATINGS_WARNING = new DependencyWarning(GENERIC_WARNING,
            DependencyService.RATINGS, List.of("guestRating"), List.of("boston-01"));
    private static final DependencyWarning AMENITIES_WARNING = new DependencyWarning(GENERIC_WARNING,
            DependencyService.AMENITIES, List.of("freeWifi", "parking", "breakfast"), List.of());
    private static final ConstraintVerificationResult SATISFIED = new ConstraintVerificationResult(
            0, VerificationState.SATISFIED);
    private static final ConstraintVerificationResult UNVERIFIED = new ConstraintVerificationResult(
            1, VerificationState.UNVERIFIED);
    private static final ContractCHotelResult VERIFIED_HOTEL = new ContractCHotelResult(HOTEL, List.of(SATISFIED, UNVERIFIED));

    private static final String HOTEL_JSON = """
            {"id":"boston-01","name":"Lantern Quay Inn","city":"Boston","nightlyPrice":0,
             "guestRating":null,"freeWifi":true,"parking":false,"breakfast":null,"freeCancellation":false}
            """;
    private static final String RATINGS_WARNING_JSON = """
            {"code":"DEPENDENCY_FAILURE","message":"Some hotel information could not be retrieved.",
             "service":"RATINGS","affectedFields":["guestRating"],"affectedHotelIds":["boston-01"]}
            """;

    private final ObjectMapper mapper = JsonMapper.builder()
            .defaultPropertyInclusion(JsonInclude.Value.construct(JsonInclude.Include.NON_EMPTY, JsonInclude.Include.NON_EMPTY))
            .build();

    @Test
    void contractAKeepsTheExistingFlatHotelAndGenericWarning() throws Exception {
        HotelSearchResponse response = new HotelSearchResponse(SearchStatus.PARTIAL_SUCCESS, List.of(HOTEL),
                List.of(GENERIC_WARNING));

        assertEquals(mapper.readTree("""
                {"status":"PARTIAL_SUCCESS","hotels":[%s],"warnings":[
                  {"code":"DEPENDENCY_FAILURE","message":"Some hotel information could not be retrieved."}
                ]}
                """.formatted(HOTEL_JSON)), json(response));
    }

    @Test
    void contractBSerializesMultipleWarningsAndEmptyAffectedHotelIds() throws Exception {
        ContractBSearchResponse response = new ContractBSearchResponse(SearchStatus.PARTIAL_SUCCESS, List.of(HOTEL),
                List.of(RATINGS_WARNING, AMENITIES_WARNING));

        assertEquals(mapper.readTree("""
                {"status":"PARTIAL_SUCCESS","hotels":[%s],"warnings":[
                  %s,
                  {"code":"DEPENDENCY_FAILURE","message":"Some hotel information could not be retrieved.",
                   "service":"AMENITIES","affectedFields":["freeWifi","parking","breakfast"],"affectedHotelIds":[]}
                ]}
                """.formatted(HOTEL_JSON, RATINGS_WARNING_JSON)), json(response));
    }

    @Test
    void contractCAddsOrderedVerificationEntriesToAFlatHotel() throws Exception {
        ContractCSearchResponse response = new ContractCSearchResponse(SearchStatus.PARTIAL_SUCCESS,
                List.of(VERIFIED_HOTEL), List.of(RATINGS_WARNING));

        assertEquals(mapper.readTree("""
                {"status":"PARTIAL_SUCCESS","hotels":[
                  {"id":"boston-01","name":"Lantern Quay Inn","city":"Boston","nightlyPrice":0,
                   "guestRating":null,"freeWifi":true,"parking":false,"breakfast":null,"freeCancellation":false,
                   "constraintVerifications":[{"constraintIndex":0,"state":"SATISFIED"},
                                              {"constraintIndex":1,"state":"UNVERIFIED"}]}
                ],"warnings":[%s]}
                """.formatted(RATINGS_WARNING_JSON)), json(response));
    }

    @Test
    void allContractsSerializeEmptyHotelAndWarningLists() throws Exception {
        JsonNode expected = mapper.readTree("""
                {"status":"SUCCESS","hotels":[],"warnings":[]}
                """);

        assertEquals(expected, json(new HotelSearchResponse(SearchStatus.SUCCESS, List.of(), List.of())));
        assertEquals(expected, json(new ContractBSearchResponse(SearchStatus.SUCCESS, List.of(), List.of())));
        assertEquals(expected, json(new ContractCSearchResponse(SearchStatus.SUCCESS, List.of(), List.of())));
    }

    @Test
    void contractCKeepsVerificationArraysOnSuccessfulSearches() throws Exception {
        HotelResult ratedHotel = new HotelResult("boston-02", "Lantern Quay House", "Boston", new BigDecimal("142.5"),
                new BigDecimal("4.8"), true, true, true, false);
        ContractCSearchResponse cityOnly = new ContractCSearchResponse(SearchStatus.SUCCESS,
                List.of(new ContractCHotelResult(ratedHotel, List.of())), List.of());
        ContractCSearchResponse constrained = new ContractCSearchResponse(SearchStatus.SUCCESS,
                List.of(new ContractCHotelResult(ratedHotel, List.of(SATISFIED))), List.of());

        assertEquals(mapper.createArrayNode(), json(cityOnly).path("hotels").path(0).path("constraintVerifications"));
        assertEquals(mapper.readTree("""
                [{"constraintIndex":0,"state":"SATISFIED"}]
                """), json(constrained).path("hotels").path(0).path("constraintVerifications"));
    }

    @Test
    void projectingFixtureResponsesPreservesTheEarlierContracts() throws Exception {
        HotelResult secondHotel = new HotelResult("boston-02", "Lantern Quay House", "Boston", BigDecimal.TEN,
                new BigDecimal("4.8"), true, true, true, false);
        List<HotelResult> hotels = List.of(HOTEL, secondHotel);
        List<DependencyWarning> warnings = List.of(RATINGS_WARNING, AMENITIES_WARNING);
        HotelSearchResponse contractA = new HotelSearchResponse(SearchStatus.PARTIAL_SUCCESS, hotels, List.of(GENERIC_WARNING));
        ContractBSearchResponse contractB = new ContractBSearchResponse(SearchStatus.PARTIAL_SUCCESS, hotels, warnings);
        ContractCSearchResponse contractC = new ContractCSearchResponse(SearchStatus.PARTIAL_SUCCESS,
                List.of(VERIFIED_HOTEL, new ContractCHotelResult(secondHotel, List.of(SATISFIED,
                        new ConstraintVerificationResult(1, VerificationState.SATISFIED)))), warnings);

        ObjectNode projectedC = (ObjectNode) json(contractC);
        for (JsonNode hotel : projectedC.path("hotels")) {
            ((ObjectNode) hotel).remove("constraintVerifications");
        }
        assertEquals(json(contractB), projectedC);

        ObjectNode projectedB = (ObjectNode) json(contractB);
        JsonNode genericWarning = json(GENERIC_WARNING);
        for (JsonNode warning : projectedB.path("warnings")) {
            assertEquals(genericWarning, ((ObjectNode) warning).retain("code", "message"));
        }
        projectedB.set("warnings", mapper.createArrayNode().add(genericWarning));
        assertEquals(json(contractA), projectedB);
    }

    @Test
    void responseModelsCopyCollectionsAndRejectMutation() {
        List<String> fields = new ArrayList<>(List.of("guestRating"));
        List<String> ids = new ArrayList<>(List.of("boston-01"));
        DependencyWarning warning = new DependencyWarning(GENERIC_WARNING, DependencyService.RATINGS, fields, ids);
        List<DependencyWarning> warnings = new ArrayList<>(List.of(warning));
        List<HotelResult> hotels = new ArrayList<>(List.of(HOTEL));
        List<ConstraintVerificationResult> verifications = new ArrayList<>(List.of(UNVERIFIED));
        ContractCHotelResult hotel = new ContractCHotelResult(HOTEL, verifications);
        List<ContractCHotelResult> verifiedHotels = new ArrayList<>(List.of(hotel));
        ContractBSearchResponse contractB = new ContractBSearchResponse(SearchStatus.PARTIAL_SUCCESS, hotels, warnings);
        ContractCSearchResponse contractC = new ContractCSearchResponse(SearchStatus.PARTIAL_SUCCESS, verifiedHotels, warnings);

        fields.clear();
        ids.clear();
        warnings.clear();
        hotels.clear();
        verifications.clear();
        verifiedHotels.clear();

        assertEquals(List.of("guestRating"), warning.affectedFields());
        assertEquals(List.of("boston-01"), warning.affectedHotelIds());
        assertEquals(List.of(HOTEL), contractB.hotels());
        assertEquals(List.of(warning), contractB.warnings());
        assertEquals(List.of(UNVERIFIED), hotel.constraintVerifications());
        assertEquals(List.of(hotel), contractC.hotels());
        assertEquals(List.of(warning), contractC.warnings());
        assertThrows(UnsupportedOperationException.class, warning.affectedFields()::clear);
        assertThrows(UnsupportedOperationException.class, warning.affectedHotelIds()::clear);
        assertThrows(UnsupportedOperationException.class, contractB.hotels()::clear);
        assertThrows(UnsupportedOperationException.class, contractB.warnings()::clear);
        assertThrows(UnsupportedOperationException.class, hotel.constraintVerifications()::clear);
        assertThrows(UnsupportedOperationException.class, contractC.hotels()::clear);
        assertThrows(UnsupportedOperationException.class, contractC.warnings()::clear);
    }

    @Test
    void publicVerificationEntryRejectsNegativeIndicesAndViolatedStates() {
        assertThrows(IllegalArgumentException.class, () -> new ConstraintVerificationResult(-1, VerificationState.SATISFIED));
        assertThrows(IllegalArgumentException.class, () -> new ConstraintVerificationResult(0, VerificationState.VIOLATED));
    }

    private JsonNode json(Object response) throws Exception {
        return mapper.readTree(mapper.writeValueAsString(response));
    }
}
