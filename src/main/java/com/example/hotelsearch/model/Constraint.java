package com.example.hotelsearch.model;

import java.math.BigDecimal;

public record Constraint(ConstraintField field, ComparisonOperator operator, Value value) {
    public Constraint {
        if (field == null || operator == null) {
            throw new IllegalArgumentException("field and operator are required");
        }
        if (value == null) {
            throw new IllegalArgumentException("value is required");
        }

        switch (field) {
            case NIGHTLY_PRICE, GUEST_RATING -> {
                if (!(value instanceof NumericValue numeric) || numeric.value() == null) {
                    throw new IllegalArgumentException("value must be a number");
                }
                BigDecimal number = numeric.value();
                if (number.signum() < 0 || (field == ConstraintField.GUEST_RATING
                        && number.compareTo(BigDecimal.valueOf(5)) > 0)) {
                    throw new IllegalArgumentException(field == ConstraintField.GUEST_RATING
                            ? "guestRating must be between 0 and 5" : "nightlyPrice must be nonnegative");
                }
            }
            case FREE_WIFI, PARKING, BREAKFAST, FREE_CANCELLATION -> {
                if (operator != ComparisonOperator.EQ || !(value instanceof BooleanValue)) {
                    throw new IllegalArgumentException(field.apiName() + " requires EQ and a JSON boolean value");
                }
            }
        }
    }

    public boolean hasAvailableValue(Hotel hotel) {
        return field.read(hotel) != null;
    }

    public boolean matches(Hotel hotel) {
        Object observed = field.read(hotel);
        return switch (value) {
            case NumericValue(BigDecimal expected) ->
                    observed instanceof BigDecimal number && operator.matches(number.compareTo(expected));
            case BooleanValue(boolean expected) -> observed instanceof Boolean flag && flag == expected;
        };
    }

    public sealed interface Value permits NumericValue, BooleanValue {
    }

    public record NumericValue(BigDecimal value) implements Value {
    }

    public record BooleanValue(boolean value) implements Value {
    }
}
