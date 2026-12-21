package com.example.hotelsearch.api;

import com.example.hotelsearch.fault.DependencyService;
import com.example.hotelsearch.model.ComparisonOperator;
import com.example.hotelsearch.model.Constraint;
import com.example.hotelsearch.model.Constraint.BooleanValue;
import com.example.hotelsearch.model.Constraint.NumericValue;
import com.example.hotelsearch.model.ConstraintField;
import com.example.hotelsearch.model.Hotel;
import com.example.hotelsearch.search.SearchExecutionResult;
import com.example.hotelsearch.search.SearchOrchestrator.AttributeOutcomes;
import com.example.hotelsearch.search.SearchOrchestrator.DependencyOutcomes;
import com.example.hotelsearch.service.AmenitiesService.Amenities;
import com.example.hotelsearch.service.DependencyResult;
import com.example.hotelsearch.service.InventoryService.InventoryHotel;
import com.example.hotelsearch.verification.ConstraintVerification;
import com.example.hotelsearch.verification.HotelVerificationResult;
import com.example.hotelsearch.verification.VerificationState;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static com.example.hotelsearch.fault.DependencyService.AMENITIES;
import static com.example.hotelsearch.fault.DependencyService.CANCELLATION;
import static com.example.hotelsearch.fault.DependencyService.INVENTORY;
import static com.example.hotelsearch.fault.DependencyService.PRICING;
import static com.example.hotelsearch.fault.DependencyService.RATINGS;
import static com.example.hotelsearch.verification.VerificationState.SATISFIED;
import static com.example.hotelsearch.verification.VerificationState.UNVERIFIED;
import static java.util.stream.Collectors.toUnmodifiableMap;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ContractSearchResponseBuilderTest {
    private static final String FIRST_ID = "boston-01";
    private static final String SECOND_ID = "boston-02";
    private static final String THIRD_ID = "boston-03";
    private static final Set<String> BOSTON_IDS = Set.of(FIRST_ID, SECOND_ID, THIRD_ID);
    private static final BigDecimal SECOND_PRICE = new BigDecimal("142.5");
    private static final BigDecimal SECOND_RATING = new BigDecimal("4.8");
    private static final Amenities FIRST_AMENITIES = new Amenities(true, false, false);
    private static final Amenities SECOND_AMENITIES = new Amenities(true, true, true);
    private static final Hotel FIRST_HOTEL = new Hotel(FIRST_ID, "Lantern Quay Inn", "Boston",
            BigDecimal.ZERO, null, true, false, false, false);
    private static final Hotel SECOND_HOTEL = new Hotel(SECOND_ID, "Lantern Quay House", "Boston",
            SECOND_PRICE, SECOND_RATING, true, true, true, false);
    private static final List<InventoryHotel> INVENTORY_CANDIDATES = List.of(
            new InventoryHotel(FIRST_ID, FIRST_HOTEL.name(), "Boston"),
            new InventoryHotel(SECOND_ID, SECOND_HOTEL.name(), "Boston"),
            new InventoryHotel(THIRD_ID, "Lantern Quay Court", "Boston"));
    private static final AttributeOutcomes HEALTHY_ATTRIBUTES = new AttributeOutcomes(
            new DependencyResult<>(PRICING, Map.of(FIRST_ID, BigDecimal.ZERO, SECOND_ID, SECOND_PRICE,
                    THIRD_ID, new BigDecimal("165")), Set.of()),
            new DependencyResult<>(RATINGS, Map.of(SECOND_ID, SECOND_RATING, THIRD_ID, new BigDecimal("3.5")), Set.of()),
            new DependencyResult<>(AMENITIES, Map.of(FIRST_ID, FIRST_AMENITIES, SECOND_ID, SECOND_AMENITIES,
                    THIRD_ID, new Amenities(true, false, false)), Set.of()),
            new DependencyResult<>(CANCELLATION, Map.of(FIRST_ID, false, SECOND_ID, false, THIRD_ID, true), Set.of()));

    private static final Constraint PRICE_FLOOR = new Constraint(ConstraintField.NIGHTLY_PRICE, ComparisonOperator.GTE,
            new NumericValue(BigDecimal.ZERO));
    private static final Constraint MINIMUM_RATING = new Constraint(ConstraintField.GUEST_RATING, ComparisonOperator.GTE,
            new NumericValue(new BigDecimal("4")));
    private static final Constraint PRICE_LIMIT = new Constraint(ConstraintField.NIGHTLY_PRICE, ComparisonOperator.LT,
            new NumericValue(new BigDecimal("200")));
    private static final SearchWarning GENERIC_WARNING = new SearchWarning("DEPENDENCY_FAILURE",
            "Some hotel information could not be retrieved.");

    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void successfulSearchPreservesZeroFalseAndNaturallyMissingValuesWithoutWarnings() throws Exception {
        Constraint noParking = new Constraint(ConstraintField.PARKING, ComparisonOperator.EQ, new BooleanValue(false));
        HotelVerificationResult verifiedHotel = new HotelVerificationResult(FIRST_HOTEL,
                List.of(new ConstraintVerification(PRICE_FLOOR, SATISFIED), new ConstraintVerification(noParking, SATISFIED)));
        SearchExecutionResult execution = execution(List.of(verifiedHotel), HEALTHY_ATTRIBUTES);

        ContractCSearchResponse contractC = HotelSearchResponseBuilder.buildContractC(execution);
        assertEquals(SearchStatus.SUCCESS, contractC.status());
        assertTrue(contractC.warnings().isEmpty());
        JsonNode hotel = json(contractC).get("hotels").get(0);
        assertEquals(mapper.readTree("0"), hotel.get("nightlyPrice"));
        assertEquals(mapper.readTree("false"), hotel.get("parking"));
        assertTrue(hotel.get("guestRating").isNull());
        assertEquals(List.of(new ConstraintVerificationResult(0, SATISFIED), new ConstraintVerificationResult(1, SATISFIED)),
                contractC.hotels().getFirst().constraintVerifications());
        assertContractEquivalence(execution);
    }

    @Test
    void successfulSearchWithNoMatchesKeepsEmptyHotelsAndWarnings() throws Exception {
        SearchExecutionResult execution = execution(List.of(), HEALTHY_ATTRIBUTES);

        assertEquals(mapper.readTree("""
                {"status":"SUCCESS","hotels":[],"warnings":[]}
                """), json(HotelSearchResponseBuilder.buildContractC(execution)));
        assertContractEquivalence(execution);
    }

    @Test
    void completeRatingsFailurePreservesPartialSuccess() throws Exception {
        SearchExecutionResult execution = execution(List.of(withPriceAndRating(FIRST_HOTEL, UNVERIFIED)),
                withRatings(Map.of(), BOSTON_IDS));

        ContractBSearchResponse contractB = HotelSearchResponseBuilder.buildContractB(execution);
        assertEquals(SearchStatus.PARTIAL_SUCCESS, contractB.status());
        assertEquals(List.of(warning(RATINGS, List.of("guestRating"), List.of(FIRST_ID))), contractB.warnings());
        assertContractEquivalence(execution);
    }

    @Test
    void selectedHotelFailurePublishesOnlyReturnedIdsAndKeepsRepeatedFieldsInRequestOrder() throws Exception {
        SearchExecutionResult execution = execution(List.of(withPriceAndRating(FIRST_HOTEL, UNVERIFIED),
                withPriceAndRating(SECOND_HOTEL, SATISFIED)),
                withRatings(Map.of(SECOND_ID, SECOND_RATING), Set.of(FIRST_ID, THIRD_ID)));

        ContractCSearchResponse contractC = HotelSearchResponseBuilder.buildContractC(execution);
        assertEquals(List.of(FIRST_ID, SECOND_ID), contractC.hotels().stream().map(hotel -> hotel.hotel().id()).toList());
        assertEquals(List.of(warning(RATINGS, List.of("guestRating"), List.of(FIRST_ID))), contractC.warnings());
        assertEquals(List.of(new ConstraintVerificationResult(0, SATISFIED), new ConstraintVerificationResult(1, UNVERIFIED),
                new ConstraintVerificationResult(2, SATISFIED)), contractC.hotels().getFirst().constraintVerifications());
        assertEquals(List.of(new ConstraintVerificationResult(0, SATISFIED), new ConstraintVerificationResult(1, SATISFIED),
                new ConstraintVerificationResult(2, SATISFIED)), contractC.hotels().getLast().constraintVerifications());
        assertContractEquivalence(execution);
    }

    @Test
    void unrelatedFailureStillWarnsWhenFilteringExcludesAllAffectedHotels() throws Exception {
        Constraint exactPrice = new Constraint(ConstraintField.NIGHTLY_PRICE, ComparisonOperator.EQ, new NumericValue(SECOND_PRICE));
        HotelVerificationResult verifiedHotel = new HotelVerificationResult(SECOND_HOTEL,
                List.of(new ConstraintVerification(exactPrice, SATISFIED)));
        SearchExecutionResult execution = execution(List.of(verifiedHotel),
                withRatings(Map.of(SECOND_ID, SECOND_RATING), Set.of(FIRST_ID, THIRD_ID)));

        ContractCSearchResponse contractC = HotelSearchResponseBuilder.buildContractC(execution);
        assertEquals(SearchStatus.PARTIAL_SUCCESS, contractC.status());
        assertEquals(List.of(SECOND_ID), contractC.hotels().stream().map(hotel -> hotel.hotel().id()).toList());
        assertEquals(List.of(warning(RATINGS, List.of("guestRating"), List.of())), contractC.warnings());
        assertContractEquivalence(execution);
    }

    @Test
    void degradedSearchWithNoHotelsRetainsActualWarnings() throws Exception {
        SearchExecutionResult execution = execution(List.of(), withRatings(Map.of(), BOSTON_IDS));

        ContractCSearchResponse contractC = HotelSearchResponseBuilder.buildContractC(execution);
        assertEquals(SearchStatus.PARTIAL_SUCCESS, contractC.status());
        assertTrue(contractC.hotels().isEmpty());
        assertEquals(List.of(warning(RATINGS, List.of("guestRating"), List.of())), contractC.warnings());
        assertContractEquivalence(execution);
    }

    @Test
    void multipleFailuresUseDependencyOrderAndKeepAffectedIdsInReturnedHotelOrder() throws Exception {
        AttributeOutcomes attributes = new AttributeOutcomes(
                new DependencyResult<>(PRICING, Map.of(THIRD_ID, new BigDecimal("165")), Set.of(FIRST_ID, SECOND_ID)),
                new DependencyResult<>(RATINGS, Map.of(SECOND_ID, SECOND_RATING), Set.of(FIRST_ID, THIRD_ID)),
                new DependencyResult<>(AMENITIES, Map.of(SECOND_ID, SECOND_AMENITIES), Set.of(FIRST_ID, THIRD_ID)),
                new DependencyResult<>(CANCELLATION, Map.of(), BOSTON_IDS));
        Hotel second = new Hotel(SECOND_ID, SECOND_HOTEL.name(), "Boston", null, SECOND_RATING, true, true, true, null);
        Hotel first = new Hotel(FIRST_ID, FIRST_HOTEL.name(), "Boston", null, null, null, null, null, null);
        List<HotelVerificationResult> eligibleHotels = List.of(new HotelVerificationResult(second, List.of()),
                new HotelVerificationResult(first, List.of()));
        SearchExecutionResult execution = execution(eligibleHotels, attributes);

        List<DependencyWarning> expectedWarnings = List.of(
                warning(PRICING, List.of("nightlyPrice"), List.of(SECOND_ID, FIRST_ID)),
                warning(RATINGS, List.of("guestRating"), List.of(FIRST_ID)),
                warning(AMENITIES, List.of("freeWifi", "parking", "breakfast"), List.of(FIRST_ID)),
                warning(CANCELLATION, List.of("freeCancellation"), List.of(SECOND_ID, FIRST_ID)));
        ContractBSearchResponse contractB = HotelSearchResponseBuilder.buildContractB(execution);
        ContractCSearchResponse contractC = HotelSearchResponseBuilder.buildContractC(execution);
        assertEquals(expectedWarnings, contractB.warnings());
        assertEquals(expectedWarnings, contractC.warnings());
        assertEquals(List.of(SECOND_ID, FIRST_ID), contractB.hotels().stream().map(HotelResult::id).toList());
        for (ContractCHotelResult hotel : contractC.hotels()) {
            assertTrue(hotel.constraintVerifications().isEmpty());
        }
        assertEquals(contractB, HotelSearchResponseBuilder.buildContractB(execution));
        assertEquals(contractC, HotelSearchResponseBuilder.buildContractC(execution));
        assertContractEquivalence(execution);
        assertEquals(eligibleHotels, execution.eligibleHotels());
        assertEquals(INVENTORY_CANDIDATES, execution.dependencyOutcomes().candidates());
        assertEquals(attributes, execution.dependencyOutcomes().attributes().orElseThrow());
        assertEquals(BOSTON_IDS, execution.dependencyOutcomes().attributes().orElseThrow().cancellation().unavailableHotelIds());
    }

    @Test
    void criticalInventoryFailureWarnsOnlyForInventoryAndKeepsFailureStatus() throws Exception {
        DependencyResult<InventoryHotel> inventory = new DependencyResult<>(INVENTORY, Map.of(), BOSTON_IDS);
        SearchExecutionResult execution = new SearchExecutionResult(List.of(),
                new DependencyOutcomes(inventory, List.of(), Optional.empty()));

        ContractBSearchResponse contractB = HotelSearchResponseBuilder.buildContractB(execution);
        assertEquals(SearchStatus.FAILURE, contractB.status());
        assertTrue(contractB.hotels().isEmpty());
        assertEquals(List.of(warning(INVENTORY, List.of("id", "name", "city"), List.of())), contractB.warnings());
        assertContractEquivalence(execution);
    }

    @Test
    void contractCCopiesStoredVerificationStatesWithoutInferringStatusOrRecheckingValues() {
        // Deliberately supply UNVERIFIED even though the rating is present to test mapping in isolation.
        HotelVerificationResult stored = new HotelVerificationResult(SECOND_HOTEL,
                List.of(new ConstraintVerification(MINIMUM_RATING, UNVERIFIED)));
        SearchExecutionResult execution = execution(List.of(stored), HEALTHY_ATTRIBUTES);

        ContractCSearchResponse contractC = HotelSearchResponseBuilder.buildContractC(execution);
        assertEquals(SearchStatus.SUCCESS, contractC.status());
        assertEquals(SECOND_RATING, contractC.hotels().getFirst().hotel().guestRating());
        assertEquals(List.of(new ConstraintVerificationResult(0, UNVERIFIED)),
                contractC.hotels().getFirst().constraintVerifications());
        assertFalse(execution.dependencyOutcomes().hasFailures());
    }

    private void assertContractEquivalence(SearchExecutionResult execution) throws Exception {
        ObjectNode contractC = json(HotelSearchResponseBuilder.buildContractC(execution));
        ObjectNode contractB = json(HotelSearchResponseBuilder.buildContractB(execution));
        ObjectNode contractA = json(HotelSearchResponseBuilder.build(execution));

        for (JsonNode hotel : contractC.get("hotels")) {
            ((ObjectNode) hotel).remove("constraintVerifications");
        }
        assertEquals(contractB, contractC);

        Set<JsonNode> genericWarnings = new LinkedHashSet<>();
        for (JsonNode warning : contractB.get("warnings")) {
            genericWarnings.add(((ObjectNode) warning).remove(List.of("service", "affectedFields", "affectedHotelIds")));
        }
        contractB.set("warnings", mapper.createArrayNode().addAll(genericWarnings));
        assertEquals(contractA, contractB);
    }

    private ObjectNode json(Object response) throws Exception {
        return (ObjectNode) mapper.readTree(mapper.writeValueAsString(response));
    }

    private static SearchExecutionResult execution(List<HotelVerificationResult> eligibleHotels, AttributeOutcomes attributes) {
        DependencyResult<InventoryHotel> inventory = new DependencyResult<>(INVENTORY, INVENTORY_CANDIDATES.stream()
                .collect(toUnmodifiableMap(InventoryHotel::id, hotel -> hotel)), Set.of());
        return new SearchExecutionResult(eligibleHotels, new DependencyOutcomes(inventory, INVENTORY_CANDIDATES, Optional.of(attributes)));
    }

    private static AttributeOutcomes withRatings(Map<String, BigDecimal> ratings, Set<String> unavailableIds) {
        return new AttributeOutcomes(HEALTHY_ATTRIBUTES.pricing(), new DependencyResult<>(RATINGS, ratings, unavailableIds),
                HEALTHY_ATTRIBUTES.amenities(), HEALTHY_ATTRIBUTES.cancellation());
    }

    private static HotelVerificationResult withPriceAndRating(Hotel hotel, VerificationState ratingState) {
        return new HotelVerificationResult(hotel, List.of(new ConstraintVerification(PRICE_FLOOR, SATISFIED),
                new ConstraintVerification(MINIMUM_RATING, ratingState), new ConstraintVerification(PRICE_LIMIT, SATISFIED)));
    }

    private static DependencyWarning warning(DependencyService service, List<String> fields, List<String> hotelIds) {
        return new DependencyWarning(GENERIC_WARNING, service, fields, hotelIds);
    }
}
