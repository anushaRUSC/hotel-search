package com.example.hotelsearch.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.math.BigDecimal;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

@SpringBootTest
@AutoConfigureMockMvc
class DegradedHotelSearchHttpTest {
    private static final String SCENARIO_HEADER = "X-Experiment-Scenario";
    private static final String ATTEMPT_HEADER = "X-Experiment-Attempt";
    private static final String BOSTON_01 = """
            {"city":"Boston","constraints":[
              {"field":"nightlyPrice","operator":"EQ","value":119},
              {"field":"guestRating","operator":"GTE","value":4}
            ]}
            """;
    private static final String GENERIC_WARNINGS = """
            [{"code":"DEPENDENCY_FAILURE","message":"Some hotel information could not be retrieved."}]
            """;

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper mapper;

    @Test
    void completeTemporaryFailureReturnsOnlyPublicFieldsAndRecoversOnAttemptTwo() throws Exception {
        JsonNode first = search(BOSTON_01, "RATINGS_TEMPORARY", "1");
        assertEquals(mapper.readTree("""
                {"status":"PARTIAL_SUCCESS","hotels":[
                  {"id":"boston-01","name":"Lantern Quay Inn","city":"Boston","nightlyPrice":119,
                   "guestRating":null,"freeWifi":true,"parking":true,"breakfast":false,"freeCancellation":false}
                ],"warnings":%s}
                """.formatted(GENERIC_WARNINGS)), first);

        JsonNode second = search(BOSTON_01, "RATINGS_TEMPORARY", "2");
        assertEquals(search(BOSTON_01, null, null), second);
        assertEquals("SUCCESS", second.get("status").asText());
        assertEquals(new BigDecimal("4.1"), second.get("hotels").get(0).get("guestRating").decimalValue());
        assertEquals(mapper.createArrayNode(), second.get("warnings"));
    }

    @Test
    void completePersistentFailureReturnsTheSameDegradedResponseOnBothAttempts() throws Exception {
        JsonNode second = search(BOSTON_01, "RATINGS_PERSISTENT", "2");
        JsonNode first = search(BOSTON_01, "RATINGS_PERSISTENT", "1");
        assertDegraded(first);
        assertEquals(first, second);
        assertEquals(List.of("boston-01"), first.get("hotels").findValuesAsText("id"));
        assertTrue(first.get("hotels").get(0).get("guestRating").isNull());
    }

    @Test
    void selectedHotelFailureKeepsEligibleCandidatesAndExcludesKnownViolations() throws Exception {
        JsonNode response = search("""
                {"city":"Boston","constraints":[
                  {"field":"guestRating","operator":"GTE","value":4},
                  {"field":"nightlyPrice","operator":"LT","value":200}
                ]}
                """, "RATINGS_PARTIAL_TEMPORARY", "1");
        assertDegraded(response);
        JsonNode hotels = response.get("hotels");
        assertEquals(List.of("boston-01", "boston-02", "boston-03", "boston-04", "boston-07", "boston-08", "boston-10"),
                hotels.findValuesAsText("id"));
        assertTrue(hotels.get(0).get("guestRating").isNull());
        assertEquals(new BigDecimal("4.8"), hotels.get(1).get("guestRating").decimalValue());
        assertTrue(hotels.get(2).get("guestRating").isNull());
    }

    @Test
    void simultaneousFailuresReturnOneWarningAndOnlyRecoveredAttributesOnAttemptTwo() throws Exception {
        String criteria = """
                {"city":"Boston","constraints":[{"field":"nightlyPrice","operator":"EQ","value":142.5}]}
                """;
        JsonNode first = search(criteria, "MULTIPLE_DEPENDENCIES_PARTIAL_RECOVERY", "1");
        JsonNode second = search(criteria, "MULTIPLE_DEPENDENCIES_PARTIAL_RECOVERY", "2");
        assertDegraded(first);
        assertDegraded(second);
        JsonNode firstHotels = first.get("hotels");
        JsonNode secondHotels = second.get("hotels");
        assertEquals(List.of("boston-02"), firstHotels.findValuesAsText("id"));
        assertEquals(List.of("boston-02"), secondHotels.findValuesAsText("id"));
        assertTrue(firstHotels.get(0).get("guestRating").isNull());
        assertTrue(secondHotels.get(0).get("guestRating").isNull());
        assertTrue(firstHotels.get(0).get("parking").isNull());
        assertEquals(mapper.getNodeFactory().booleanNode(true), secondHotels.get(0).get("parking"));
    }

    @Test
    void failureUnrelatedToTheConstraintsStillDegradesFilteredResults() throws Exception {
        String criteria = """
                {"city":"Boston","constraints":[{"field":"nightlyPrice","operator":"EQ","value":89}]}
                """;
        JsonNode healthy = search(criteria, null, null);
        JsonNode affected = search(criteria, "RATINGS_PARTIAL_TEMPORARY", "1");
        assertDegraded(affected);
        assertEquals(List.of("boston-07"), affected.get("hotels").findValuesAsText("id"));
        assertEquals(healthy.get("hotels"), affected.get("hotels"));
    }

    @Test
    void emptyHotelListStillReportsAnObservedFailure() throws Exception {
        String criteria = """
                {"city":"Boston","constraints":[{"field":"nightlyPrice","operator":"LT","value":0}]}
                """;
        assertEquals(mapper.readTree("""
                {"status":"SUCCESS","hotels":[],"warnings":[]}
                """), search(criteria, null, null));
        assertEquals(mapper.readTree("""
                {"status":"PARTIAL_SUCCESS","hotels":[],"warnings":%s}
                """.formatted(GENERIC_WARNINGS)), search(criteria, "RATINGS_TEMPORARY", "1"));
    }

    @Test
    void configurationThatDoesNotAffectAnyExecutedCallLeavesResponseSuccessful() throws Exception {
        String austin = """
                {"city":"Austin","constraints":[]}
                """;
        assertEquals(search(austin, null, null), search(austin, "RATINGS_PARTIAL_TEMPORARY", "1"));
        assertEquals(mapper.readTree("""
                {"status":"SUCCESS","hotels":[],"warnings":[]}
                """), search("""
                {"city":"Unlisted City","constraints":[]}
                """, "RATINGS_TEMPORARY", "1"));
    }

    @ParameterizedTest
    @MethodSource("invalidHeaders")
    void rejectsInvalidExperimentParametersWithGenericProblemDetails(String scenario, String attempt) throws Exception {
        MockHttpServletResponse response = request(BOSTON_01, scenario, attempt);
        assertEquals(400, response.getStatus());
        assertTrue(response.getContentType().startsWith(MediaType.APPLICATION_PROBLEM_JSON_VALUE));
        JsonNode problem = mapper.readTree(response.getContentAsString());
        assertEquals(400, problem.get("status").asInt());
        assertEquals("Supply both experiment headers with a configured scenario ID and an attempt of 1 or 2",
                problem.get("detail").asText());
    }

    private static Stream<Arguments> invalidHeaders() {
        return Stream.of(
                Arguments.of(null, "1"),
                Arguments.of("NO_FAILURE", null),
                Arguments.of("UNRECOGNIZED_SCENARIO", "1"),
                Arguments.of("", "1"),
                Arguments.of("  ", "1"),
                Arguments.of("NO_FAILURE", ""),
                Arguments.of("NO_FAILURE", "  "),
                Arguments.of("NO_FAILURE", "3"),
                Arguments.of("NO_FAILURE", "0"),
                Arguments.of("NO_FAILURE", "retry"),
                Arguments.of("NO_FAILURE", "1.0"),
                Arguments.of("NO_FAILURE", "01"));
    }

    private void assertDegraded(JsonNode response) throws Exception {
        assertEquals("PARTIAL_SUCCESS", response.get("status").asText());
        assertEquals(mapper.readTree(GENERIC_WARNINGS), response.get("warnings"));
    }

    private JsonNode search(String criteria, String scenario, String attempt) throws Exception {
        MockHttpServletResponse response = request(criteria, scenario, attempt);
        assertEquals(200, response.getStatus());
        return mapper.readTree(response.getContentAsString());
    }

    private MockHttpServletResponse request(String criteria, String scenario, String attempt) throws Exception {
        MockHttpServletRequestBuilder request = post("/hotels/search").contentType(MediaType.APPLICATION_JSON).content(criteria);
        if (scenario != null) {
            request.header(SCENARIO_HEADER, scenario);
        }
        if (attempt != null) {
            request.header(ATTEMPT_HEADER, attempt);
        }
        return mvc.perform(request).andReturn().getResponse();
    }
}
