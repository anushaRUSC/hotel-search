package com.example.hotelsearch.model;

import java.util.List;

public record SearchCriteria(String city, List<Constraint> constraints) {
    public SearchCriteria {
        constraints = List.copyOf(constraints);
    }
}
