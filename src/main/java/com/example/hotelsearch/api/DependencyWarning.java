package com.example.hotelsearch.api;

import com.example.hotelsearch.fault.DependencyService;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonUnwrapped;

import java.util.List;
import java.util.Objects;

@JsonInclude(JsonInclude.Include.ALWAYS)
public record DependencyWarning(@JsonUnwrapped SearchWarning warning, DependencyService service,
                                List<String> affectedFields, List<String> affectedHotelIds) {
    public DependencyWarning {
        Objects.requireNonNull(warning, "warning is required");
        Objects.requireNonNull(service, "service is required");
        affectedFields = List.copyOf(affectedFields);
        affectedHotelIds = List.copyOf(affectedHotelIds);
    }
}
