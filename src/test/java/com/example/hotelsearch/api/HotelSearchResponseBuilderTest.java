package com.example.hotelsearch.api;

import com.example.hotelsearch.model.Hotel;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class HotelSearchResponseBuilderTest {
    @Test
    void buildsASuccessEnvelopeWithEmptyLists() {
        assertEquals(new HotelSearchResponse(SearchStatus.SUCCESS, List.of(), List.of()),
                HotelSearchResponseBuilder.success(List.of()));
    }

    @Test
    void mapsDomainValuesToThePublicHotel() {
        var hotel = new Hotel("a", "Alpha", "Austin", BigDecimal.ZERO, null, null, false, true, null);
        var result = new HotelResult("a", "Alpha", "Austin", BigDecimal.ZERO, null, null, false, true, null);
        assertEquals(new HotelSearchResponse(SearchStatus.SUCCESS, List.of(result), List.of()),
                HotelSearchResponseBuilder.success(List.of(hotel)));
    }
}
