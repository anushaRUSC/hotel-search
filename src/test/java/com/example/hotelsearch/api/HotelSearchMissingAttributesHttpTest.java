package com.example.hotelsearch.api;

import com.example.hotelsearch.fault.DependencyService;
import com.example.hotelsearch.search.SearchOrchestrator;
import com.example.hotelsearch.service.AmenitiesService.Amenities;
import com.example.hotelsearch.service.DependencyResult;
import com.example.hotelsearch.service.InventoryService.InventoryHotel;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.bean.override.convention.TestBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.math.BigDecimal;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

@SpringBootTest(properties = "spring.jackson.default-property-inclusion=non_empty")
@AutoConfigureMockMvc
class HotelSearchMissingAttributesHttpTest {
    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper mapper;

    @TestBean(enforceOverride = true)
    private SearchOrchestrator searchOrchestrator;

    static SearchOrchestrator searchOrchestrator() {
        return new SearchOrchestrator(
                (city, context) -> new DependencyResult<>(DependencyService.INVENTORY,
                        Map.of("test-01", new InventoryHotel("test-01", "Fixture Hotel", city)), Set.of()),
                (ids, context) -> new DependencyResult<>(DependencyService.PRICING, Map.of("test-01", BigDecimal.ZERO), Set.of()),
                (ids, context) -> new DependencyResult<>(DependencyService.RATINGS, Map.of(),
                        context.scenarioId().equals("RATINGS_TEMPORARY") && context.attempt() == 1 ? Set.copyOf(ids) : Set.of()),
                (ids, context) -> new DependencyResult<>(DependencyService.AMENITIES,
                        Map.of("test-01", new Amenities(null, false, null)), Set.of()),
                (ids, context) -> new DependencyResult<>(DependencyService.CANCELLATION, Map.of(), Set.of()));
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void includesNullValuesAlongsideObservedFalseAndZero(boolean degraded) throws Exception {
        MockHttpServletRequestBuilder request = post("/hotels/search").contentType(MediaType.APPLICATION_JSON).content("""
                {"city":"Austin","constraints":[
                  {"field":"nightlyPrice","operator":"EQ","value":0},
                  {"field":"parking","operator":"EQ","value":false}
                ]}
                """);
        if (degraded) {
            request.header("X-Experiment-Scenario", "RATINGS_TEMPORARY").header("X-Experiment-Attempt", "1");
        }
        MockHttpServletResponse response = mvc.perform(request).andReturn().getResponse();
        assertEquals(200, response.getStatus());
        String status = degraded ? "PARTIAL_SUCCESS" : "SUCCESS";
        String warnings = degraded ? """
                [{"code":"DEPENDENCY_FAILURE","message":"Some hotel information could not be retrieved."}]
                """ : "[]";
        assertEquals(mapper.readTree("""
                {"status":"%s","hotels":[
                  {"id":"test-01","name":"Fixture Hotel","city":"Austin",
                   "nightlyPrice":0,"guestRating":null,"freeWifi":null,"parking":false,
                   "breakfast":null,"freeCancellation":null}
                ],"warnings":%s}
                """.formatted(status, warnings)), mapper.readTree(response.getContentAsString()));
    }

    @Test
    void contractCPreservesNullFalseAndZeroAlongsideVerificationStates() throws Exception {
        MockHttpServletResponse response = mvc.perform(post("/hotels/search")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-Experiment-Contract", "C")
                        .header("X-Experiment-Scenario", "RATINGS_TEMPORARY")
                        .header("X-Experiment-Attempt", "1")
                        .content("""
                                {"city":"Austin","constraints":[
                                  {"field":"nightlyPrice","operator":"EQ","value":0},
                                  {"field":"parking","operator":"EQ","value":false},
                                  {"field":"guestRating","operator":"GTE","value":4}
                                ]}
                                """))
                .andReturn().getResponse();
        assertEquals(200, response.getStatus());
        assertEquals(mapper.readTree("""
                {"status":"PARTIAL_SUCCESS","hotels":[
                  {"id":"test-01","name":"Fixture Hotel","city":"Austin",
                   "nightlyPrice":0,"guestRating":null,"freeWifi":null,"parking":false,
                   "breakfast":null,"freeCancellation":null,"constraintVerifications":[
                     {"constraintIndex":0,"state":"SATISFIED"},
                     {"constraintIndex":1,"state":"SATISFIED"},
                     {"constraintIndex":2,"state":"UNVERIFIED"}
                   ]}
                ],"warnings":[
                  {"code":"DEPENDENCY_FAILURE","message":"Some hotel information could not be retrieved.",
                   "service":"RATINGS","affectedFields":["guestRating"],"affectedHotelIds":["test-01"]}
                ]}
                """), mapper.readTree(response.getContentAsString()));
    }
}
