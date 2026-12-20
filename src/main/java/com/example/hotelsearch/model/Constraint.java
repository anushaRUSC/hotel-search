package com.example.hotelsearch.model;

import java.math.BigDecimal;

public record Constraint(String id, ConstraintField field, ComparisonOperator operator, Value value) {
    public boolean matches(Hotel hotel) {
        Object observed = field.read(hotel);
        return switch (value) {
            case NumericValue(var expected) ->
                    observed instanceof BigDecimal number && operator.matches(number.compareTo(expected));
            case BooleanValue(var expected) -> observed instanceof Boolean flag && flag == expected;
        };
    }

    public sealed interface Value permits NumericValue, BooleanValue {
    }

    public record NumericValue(BigDecimal value) implements Value {
    }

    public record BooleanValue(boolean value) implements Value {
    }
}
