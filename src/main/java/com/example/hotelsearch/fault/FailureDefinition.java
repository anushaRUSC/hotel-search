package com.example.hotelsearch.fault;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.JsonNode;

import java.util.ArrayList;
import java.util.List;

public record FailureDefinition(DependencyService service, HotelScope hotelScope, List<String> hotelIds) {
    public FailureDefinition {
        hotelIds = hotelIds == null ? null : List.copyOf(hotelIds);
    }

    @JsonCreator
    static FailureDefinition fromJson(@JsonProperty("service") DependencyService service,
                                      @JsonProperty("hotelScope") HotelScope hotelScope,
                                      @JsonProperty("hotelIds") JsonNode hotelIds) {
        // Jackson supplies a NullNode for an explicit null and Java null for an omitted property.
        if (hotelIds == null) {
            return new FailureDefinition(service, hotelScope, null);
        }
        if (!hotelIds.isArray()) {
            throw new IllegalArgumentException("hotelIds must be an array when present");
        }
        List<String> ids = new ArrayList<>();
        for (JsonNode id : hotelIds) {
            if (!id.isTextual()) {
                throw new IllegalArgumentException("hotelIds[" + ids.size() + "] must be a string");
            }
            ids.add(id.textValue());
        }
        return new FailureDefinition(service, hotelScope, ids);
    }
}
