package com.example.hotelsearch.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

@SpringBootTest
@AutoConfigureMockMvc
class HotelSearchHttpTest {
    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper mapper;

    @Test
    void filtersRealCatalogByNormalizedCityAndEveryConstraint() throws Exception {
        MockHttpServletResponse response = search("""
                {"city":"  AUSTIN  ","constraints":[
                  {"field":"nightlyPrice","operator":"LTE","value":112},
                  {"field":"guestRating","operator":"GTE","value":3.5},
                  {"field":"parking","operator":"EQ","value":false}
                ]}
                """);
        assertEquals(200, response.getStatus());
        assertEquals(mapper.readTree("""
                {"status":"SUCCESS","hotels":[
                  {"id":"austin-01","name":"Pecan Switch House","city":"Austin",
                   "nightlyPrice":112,"guestRating":3.8,"freeWifi":true,"parking":false,
                   "breakfast":false,"freeCancellation":true}
                ],"warnings":[]}
                """), mapper.readTree(response.getContentAsString()));
    }

    @Test
    void filtersByBothBoundsOnTheSameField() throws Exception {
        MockHttpServletResponse response = search("""
                {"city":"Austin","constraints":[
                  {"field":"nightlyPrice","operator":"GTE","value":112},
                  {"field":"nightlyPrice","operator":"LT","value":135.5}
                ]}
                """);
        assertEquals(200, response.getStatus());
        JsonNode hotels = mapper.readTree(response.getContentAsString()).get("hotels");
        assertEquals(2, hotels.size());
        assertEquals("austin-01", hotels.get(0).get("id").asText());
        assertEquals("austin-09", hotels.get(1).get("id").asText());
    }

    @ParameterizedTest
    @CsvSource({"nightlyPrice, LT, 112, 1", "guestRating, GT, 4.5, 2", "freeWifi, EQ, false, 2",
            "parking, EQ, false, 4", "breakfast, EQ, true, 4", "freeCancellation, EQ, true, 5"})
    void acceptsEachPublicFieldName(String field, String operator, String value, int expectedMatches) throws Exception {
        MockHttpServletResponse response = search("""
                {"city":"Austin","constraints":[{"field":"%s","operator":"%s","value":%s}]}
                """.formatted(field, operator, value));
        assertEquals(200, response.getStatus());
        assertEquals(expectedMatches, mapper.readTree(response.getContentAsString()).get("hotels").size());
    }

    @Test
    void returnsStableOrderForCityOnlySearch() throws Exception {
        MockHttpServletResponse response = search("""
                {"city":"Austin","constraints":[]}
                """);
        assertEquals(200, response.getStatus());
        JsonNode body = mapper.readTree(response.getContentAsString());
        assertEquals("SUCCESS", body.get("status").asText());
        assertEquals(mapper.createArrayNode(), body.get("warnings"));
        JsonNode hotels = body.get("hotels");
        assertEquals(10, hotels.size());
        for (int i = 0; i < hotels.size(); i++) {
            assertEquals("austin-%02d".formatted(i + 1), hotels.get(i).get("id").asText());
        }
    }

    @Test
    void explicitNoFailureScenarioMatchesSearchWithoutHeaders() throws Exception {
        String body = """
                {"city":"Boston","constraints":[{"field":"guestRating","operator":"GTE","value":4}]}
                """;
        MockHttpServletResponse healthy = search(body);
        MockHttpServletResponse withHeaders = mvc.perform(post("/hotels/search")
                        .contentType(MediaType.APPLICATION_JSON).content(body)
                        .header("X-Experiment-Scenario", "NO_FAILURE").header("X-Experiment-Attempt", "1"))
                .andReturn().getResponse();

        assertEquals(200, healthy.getStatus());
        assertEquals(healthy.getStatus(), withHeaders.getStatus());
        assertEquals(mapper.readTree(healthy.getContentAsString()), mapper.readTree(withHeaders.getContentAsString()));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            """
            {"city":"Unknown City","constraints":[]}
            """,
            """
            {"city":"Austin","constraints":[{"field":"nightlyPrice","operator":"LT","value":0}]}
            """,
            """
            {"city":"Austin","constraints":[
              {"field":"nightlyPrice","operator":"LTE","value":111.99999999999999999999},
              {"field":"parking","operator":"EQ","value":false}
            ]}
            """
    })
    void returnsSuccessfulEmptyArraysForNoMatches(String body) throws Exception {
        MockHttpServletResponse response = search(body);
        assertEquals(200, response.getStatus());
        assertEquals(mapper.readTree("""
                {"status":"SUCCESS","hotels":[],"warnings":[]}
                """), mapper.readTree(response.getContentAsString()));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{", "[]", "null", "{}", "{\"constraints\":[]}",
            "{\"city\":1,\"constraints\":[]}", "{\"city\":true,\"constraints\":[]}",
            "{\"city\":\"   \",\"constraints\":[]}", "{\"city\":\"Austin\",\"constraints\":[]}{}",
            "{\"city\":\"Austin\"}", "{\"city\":\"Austin\",\"constraints\":null}",
            "{\"city\":\"Austin\",\"constraints\":{}}", "{\"city\":\"Austin\",\"constraints\":[null]}",
            "{\"city\":\"Austin\",\"constraints\":[],\"limit\":1}"
    })
    void rejectsInvalidRequestShapes(String body) throws Exception {
        assertBadRequest(body);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            """
            {"operator":"EQ","value":4}
            """,
            """
            {"field":"guestRating","value":4}
            """,
            """
            {"field":"guestRating","operator":"EQ"}
            """,
            """
            {"field":"guestRating","operator":"EQ","value":null}
            """,
            """
            {"field":"guestRating","operator":"EQ","value":"4"}
            """,
            """
            {"field":"guestRating","operator":"EQ","value":true}
            """,
            """
            {"field":"guestRating","operator":"EQ","value":5.01}
            """,
            """
            {"field":"guestRating","operator":"EQ","value":-0.01}
            """,
            """
            {"field":"nightlyPrice","operator":"LTE","value":-1}
            """,
            """
            {"field":"freeWifi","operator":"GT","value":true}
            """,
            """
            {"field":"freeWifi","operator":"EQ","value":0}
            """,
            """
            {"field":"freeWifi","operator":"EQ","value":"false"}
            """,
            """
            {"field":"stars","operator":"EQ","value":4}
            """,
            """
            {"field":"GUEST_RATING","operator":"EQ","value":4}
            """,
            """
            {"field":" guestRating ","operator":"EQ","value":4}
            """,
            """
            {"field":0,"operator":"EQ","value":4}
            """,
            """
            {"field":"guestRating","operator":"NE","value":4}
            """,
            """
            {"field":"guestRating","operator":" EQ ","value":4}
            """,
            """
            {"field":"guestRating","operator":0,"value":4}
            """,
            """
            {"field":"guestRating","operator":"EQ","value":4,"optional":true}
            """
    })
    void rejectsInvalidConstraintProperties(String constraint) throws Exception {
        assertBadRequest("""
                {"city":"Austin","constraints":[%s]}
                """.formatted(constraint));
    }

    @Test
    void rejectsLegacyConstraintIdAsUnknownProperty() throws Exception {
        assertBadRequest("""
                {"city":"Austin","constraints":[
                  {"id":"C1","field":"nightlyPrice","operator":"LTE","value":200}
                ]}
                """);
    }

    private void assertBadRequest(String body) throws Exception {
        MockHttpServletResponse response = search(body);
        assertEquals(400, response.getStatus(), body);
        assertTrue(response.getContentType().startsWith(MediaType.APPLICATION_PROBLEM_JSON_VALUE));
        assertEquals(400, mapper.readTree(response.getContentAsString()).get("status").asInt());
    }

    private MockHttpServletResponse search(String body) throws Exception {
        return mvc.perform(post("/hotels/search").contentType(MediaType.APPLICATION_JSON).content(body))
                .andReturn().getResponse();
    }
}
