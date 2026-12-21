package com.example.hotelsearch.api;

import com.example.hotelsearch.fault.DependencyService;
import com.example.hotelsearch.fault.ExperimentContext;
import com.example.hotelsearch.model.SearchCriteria;
import com.example.hotelsearch.search.SearchOrchestrator;
import com.example.hotelsearch.verification.VerificationState;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import static com.example.hotelsearch.verification.VerificationState.SATISFIED;
import static com.example.hotelsearch.verification.VerificationState.UNVERIFIED;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class CrossContractHotelSearchHttpTest {
    private static final String CONTRACT = "X-Experiment-Contract";
    private static final String SCENARIO = "X-Experiment-Scenario";
    private static final String ATTEMPT = "X-Experiment-Attempt";
    private static final String CITY_ONLY = """
            {"city":"Boston","constraints":[]}
            """;
    private static final String BOUNDED_RATING_SEARCH = """
            {"city":"Boston","constraints":[
              {"field":"nightlyPrice","operator":"GTE","value":119},
              {"field":"nightlyPrice","operator":"LTE","value":142.5},
              {"field":"guestRating","operator":"GTE","value":4}
            ]}
            """;

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper mapper;

    @MockitoSpyBean
    private SearchOrchestrator orchestrator;

    @Test
    void selectsContractsForAHealthySearchAndDefaultsToA() throws Exception {
        ContractResponses responses = searchUnderAllContracts(BOUNDED_RATING_SEARCH, null, null);
        assertEquals(responses.a(), search(BOUNDED_RATING_SEARCH, null, null));
        assertEquals("SUCCESS", responses.c().path("status").asText());
        assertWarnings(responses);
        assertHotelIds(responses.c(), "boston-01", "boston-02");
        for (JsonNode hotel : responses.c().path("hotels")) {
            assertVerifications(hotel, SATISFIED, SATISFIED, SATISFIED);
        }
    }

    @Test
    void returnsEmptyVerificationArraysForCityOnlySearches() throws Exception {
        ContractResponses healthy = searchUnderAllContracts(CITY_ONLY, null, null);
        ContractResponses degraded = searchUnderAllContracts(CITY_ONLY, "RATINGS_TEMPORARY", "1");
        assertEquals("SUCCESS", healthy.c().path("status").asText());
        assertEquals("PARTIAL_SUCCESS", degraded.c().path("status").asText());
        assertEquals(10, healthy.c().path("hotels").size());
        assertEquals(10, degraded.c().path("hotels").size());
        for (JsonNode hotel : healthy.c().path("hotels")) {
            assertVerifications(hotel);
        }
        for (JsonNode hotel : degraded.c().path("hotels")) {
            assertVerifications(hotel);
            assertTrue(hotel.path("guestRating").isNull());
        }
    }

    @ParameterizedTest
    @CsvSource({"RATINGS_TEMPORARY, 1", "RATINGS_PERSISTENT, 1", "RATINGS_PERSISTENT, 2"})
    void preservesCompleteRatingsFailures(String scenario, String attempt) throws Exception {
        ContractResponses responses = searchUnderAllContracts(BOUNDED_RATING_SEARCH, scenario, attempt);
        assertEquals(responses.a(), search(BOUNDED_RATING_SEARCH, scenario, attempt));
        assertEquals("PARTIAL_SUCCESS", responses.c().path("status").asText());
        assertHotelIds(responses.c(), "boston-01", "boston-02", "boston-09");
        assertWarnings(responses, ratingsWarning("boston-01", "boston-02", "boston-09"));
        for (JsonNode hotel : responses.c().path("hotels")) {
            assertTrue(hotel.path("guestRating").isNull());
            assertVerifications(hotel, SATISFIED, SATISFIED, UNVERIFIED);
        }
        assertTrue(responses.c().at("/hotels/2/freeWifi").isBoolean());
        assertEquals(false, responses.c().at("/hotels/2/freeWifi").booleanValue());
    }

    @Test
    void restoresRatingsOnTheSecondTemporaryAttempt() throws Exception {
        ContractResponses recovered = searchUnderAllContracts(BOUNDED_RATING_SEARCH, "RATINGS_TEMPORARY", "2");
        assertEquals(search(BOUNDED_RATING_SEARCH, null, null, "C"), recovered.c());
        assertEquals("SUCCESS", recovered.c().path("status").asText());
        assertHotelIds(recovered.c(), "boston-01", "boston-02");
        assertWarnings(recovered);
        for (JsonNode hotel : recovered.c().path("hotels")) {
            assertVerifications(hotel, SATISFIED, SATISFIED, SATISFIED);
        }
    }

    @Test
    void listsOnlyReturnedAffectedHotelsForSelectedHotelFailures() throws Exception {
        ContractResponses responses = searchUnderAllContracts(BOUNDED_RATING_SEARCH, "RATINGS_PARTIAL_TEMPORARY", "1");
        assertEquals("PARTIAL_SUCCESS", responses.c().path("status").asText());
        assertHotelIds(responses.c(), "boston-01", "boston-02");
        assertWarnings(responses, ratingsWarning("boston-01"));
        assertTrue(responses.c().at("/hotels/0/guestRating").isNull());
        assertEquals(mapper.readTree("4.8"), responses.c().at("/hotels/1/guestRating"));
        assertVerifications(responses.c().at("/hotels/0"), SATISFIED, SATISFIED, UNVERIFIED);
        assertVerifications(responses.c().at("/hotels/1"), SATISFIED, SATISFIED, SATISFIED);
    }

    @Test
    void preservesBothFailuresAndTheSubsequentPartialRecovery() throws Exception {
        String request = nightlyPriceSearch("EQ", "142.5");
        ContractResponses initial = searchUnderAllContracts(request, "MULTIPLE_DEPENDENCIES_PARTIAL_RECOVERY", "1");
        ContractResponses retry = searchUnderAllContracts(request, "MULTIPLE_DEPENDENCIES_PARTIAL_RECOVERY", "2");
        assertWarnings(initial, ratingsWarning("boston-02"),
                dependencyWarning(DependencyService.AMENITIES, List.of("freeWifi", "parking", "breakfast"), "boston-02"));
        assertWarnings(retry, ratingsWarning("boston-02"));
        for (ContractResponses responses : List.of(initial, retry)) {
            assertEquals("PARTIAL_SUCCESS", responses.c().path("status").asText());
            assertHotelIds(responses.c(), "boston-02");
            assertTrue(responses.c().at("/hotels/0/guestRating").isNull());
            assertVerifications(responses.c().at("/hotels/0"), SATISFIED);
        }
        assertTrue(initial.c().at("/hotels/0/parking").isNull());
        assertEquals(mapper.readTree("true"), retry.c().at("/hotels/0/parking"));
    }

    @Test
    void reportsAnUnrelatedFailureAfterAllAffectedHotelsAreFilteredOut() throws Exception {
        ContractResponses responses = searchUnderAllContracts(nightlyPriceSearch("EQ", "89"),
                "RATINGS_PARTIAL_TEMPORARY", "1");
        assertEquals("PARTIAL_SUCCESS", responses.c().path("status").asText());
        assertHotelIds(responses.c(), "boston-07");
        assertWarnings(responses, ratingsWarning());
        assertVerifications(responses.c().at("/hotels/0"), SATISFIED);
    }

    @Test
    void distinguishesDegradedAndSuccessfulEmptySearches() throws Exception {
        String request = nightlyPriceSearch("LT", "0");
        ContractResponses healthy = searchUnderAllContracts(request, null, null);
        ContractResponses degraded = searchUnderAllContracts(request, "RATINGS_TEMPORARY", "1");
        assertEquals("SUCCESS", healthy.c().path("status").asText());
        assertEquals("PARTIAL_SUCCESS", degraded.c().path("status").asText());
        assertHotelIds(healthy.c());
        assertHotelIds(degraded.c());
        assertWarnings(healthy);
        assertWarnings(degraded, ratingsWarning());
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "  ", "D", "a", "b", "c", "B+", "A,C"})
    void rejectsInvalidContractValuesBeforeSearching(String value) throws Exception {
        assertRejected(request(CITY_ONLY, null, null).header(CONTRACT, value));
    }

    @ParameterizedTest
    @ValueSource(strings = {"A", "C"})
    void rejectsRepeatedContractValuesBeforeSearching(String secondValue) throws Exception {
        assertRejected(request(CITY_ONLY, null, null).header(CONTRACT, "A", secondValue));
    }

    @Test
    void remainsStrictAboutScenarioAndAttemptWhenAContractIsSelected() throws Exception {
        assertRejected(request(CITY_ONLY, "RATINGS_TEMPORARY", null).header(CONTRACT, "C"));
        assertRejected(request(CITY_ONLY, null, "1").header(CONTRACT, "C"));
        assertRejected(request(CITY_ONLY, "UNKNOWN_SCENARIO", "1").header(CONTRACT, "B"));
        assertRejected(request(CITY_ONLY, "RATINGS_TEMPORARY", "3").header(CONTRACT, "B"));
    }

    private ContractResponses searchUnderAllContracts(String body, String scenario, String attempt) throws Exception {
        ContractResponses responses = new ContractResponses(search(body, scenario, attempt, "A"),
                search(body, scenario, attempt, "B"), search(body, scenario, attempt, "C"));

        ObjectNode withoutVerification = responses.c().deepCopy();
        for (JsonNode hotel : withoutVerification.path("hotels")) {
            ((ObjectNode) hotel).remove("constraintVerifications");
        }
        assertEquals(responses.b(), withoutVerification);

        ObjectNode withoutDiagnostics = responses.b().deepCopy();
        Set<JsonNode> genericWarnings = new LinkedHashSet<>();
        for (JsonNode warning : withoutDiagnostics.path("warnings")) {
            ((ObjectNode) warning).remove(List.of("service", "affectedFields", "affectedHotelIds"));
            genericWarnings.add(warning);
        }
        withoutDiagnostics.putArray("warnings").addAll(genericWarnings);
        assertEquals(responses.a(), withoutDiagnostics);
        return responses;
    }

    private ObjectNode search(String body, String scenario, String attempt, String... contract) throws Exception {
        MockHttpServletRequestBuilder request = request(body, scenario, attempt);
        if (contract.length > 0) {
            request.header(CONTRACT, (Object[]) contract);
        }
        clearInvocations(orchestrator);
        String response = mvc.perform(request).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        verify(orchestrator).executeSearch(any(SearchCriteria.class), any(ExperimentContext.class));
        return (ObjectNode) mapper.readTree(response);
    }

    private void assertRejected(MockHttpServletRequestBuilder request) throws Exception {
        clearInvocations(orchestrator);
        mvc.perform(request).andExpect(status().isBadRequest());
        verifyNoInteractions(orchestrator);
    }

    private static MockHttpServletRequestBuilder request(String body, String scenario, String attempt) {
        MockHttpServletRequestBuilder request = post("/hotels/search").contentType(MediaType.APPLICATION_JSON).content(body);
        if (scenario != null) {
            request.header(SCENARIO, scenario);
        }
        if (attempt != null) {
            request.header(ATTEMPT, attempt);
        }
        return request;
    }

    private static String nightlyPriceSearch(String operator, String value) {
        return """
                {"city":"Boston","constraints":[{"field":"nightlyPrice","operator":"%s","value":%s}]}
                """.formatted(operator, value);
    }

    private static void assertHotelIds(ObjectNode response, String... expectedIds) {
        List<String> ids = new ArrayList<>();
        assertTrue(response.path("hotels").isArray());
        for (JsonNode hotel : response.path("hotels")) {
            ids.add(hotel.path("id").asText());
        }
        assertEquals(List.of(expectedIds), ids);
    }

    private void assertVerifications(JsonNode hotel, VerificationState... states) {
        ArrayNode expected = mapper.createArrayNode();
        for (int index = 0; index < states.length; index++) {
            expected.addObject().put("constraintIndex", index).put("state", states[index].name());
        }
        assertEquals(expected, hotel.path("constraintVerifications"));
    }

    private void assertWarnings(ContractResponses responses, ObjectNode... warnings) {
        ArrayNode detailed = mapper.createArrayNode().addAll(List.of(warnings));
        ArrayNode generic = mapper.createArrayNode();
        if (warnings.length > 0) {
            generic.add(genericWarning());
        }
        assertEquals(generic, responses.a().path("warnings"));
        assertEquals(detailed, responses.b().path("warnings"));
        assertEquals(detailed, responses.c().path("warnings"));
    }

    private ObjectNode ratingsWarning(String... affectedIds) {
        return dependencyWarning(DependencyService.RATINGS, List.of("guestRating"), affectedIds);
    }

    private ObjectNode dependencyWarning(DependencyService service, List<String> fields, String... affectedIds) {
        ObjectNode warning = genericWarning().put("service", service.name());
        ArrayNode affectedFields = warning.putArray("affectedFields");
        fields.forEach(affectedFields::add);
        ArrayNode affectedHotelIds = warning.putArray("affectedHotelIds");
        for (String id : affectedIds) {
            affectedHotelIds.add(id);
        }
        return warning;
    }

    private ObjectNode genericWarning() {
        return mapper.createObjectNode().put("code", "DEPENDENCY_FAILURE")
                .put("message", "Some hotel information could not be retrieved.");
    }

    private record ContractResponses(ObjectNode a, ObjectNode b, ObjectNode c) {
    }
}
