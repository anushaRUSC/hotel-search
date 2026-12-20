package com.example.hotelsearch.api;

import com.example.hotelsearch.search.SearchOrchestrator;
import com.example.hotelsearch.service.AmenitiesService.Amenities;
import com.example.hotelsearch.service.InventoryService.InventoryHotel;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.convention.TestBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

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
                city -> List.of(new InventoryHotel("test-01", "Fixture Hotel", city)),
                ids -> Map.of("test-01", BigDecimal.ZERO),
                ids -> Map.of(),
                ids -> Map.of("test-01", new Amenities(null, false, null)),
                ids -> Map.of());
    }

    @Test
    void includesNullValuesAlongsideObservedFalseAndZero() throws Exception {
        var response = mvc.perform(post("/hotels/search").contentType(MediaType.APPLICATION_JSON).content("""
                {"city":"Austin","constraints":[
                  {"id":"zero-price","field":"nightlyPrice","operator":"EQ","value":0},
                  {"id":"no-parking","field":"parking","operator":"EQ","value":false}
                ]}
                """)).andReturn().getResponse();
        assertEquals(200, response.getStatus());
        assertEquals(mapper.readTree("""
                {"status":"SUCCESS","hotels":[
                  {"id":"test-01","name":"Fixture Hotel","city":"Austin",
                   "nightlyPrice":0,"guestRating":null,"freeWifi":null,"parking":false,
                   "breakfast":null,"freeCancellation":null}
                ],"warnings":[]}
                """), mapper.readTree(response.getContentAsString()));
    }
}
