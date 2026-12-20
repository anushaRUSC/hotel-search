package com.example.hotelsearch.api;

import com.example.hotelsearch.model.ComparisonOperator;
import com.example.hotelsearch.model.ConstraintField;
import com.fasterxml.jackson.databind.JsonNode;

public record SearchConstraint(String id, ConstraintField field, ComparisonOperator operator, JsonNode value) {
}
