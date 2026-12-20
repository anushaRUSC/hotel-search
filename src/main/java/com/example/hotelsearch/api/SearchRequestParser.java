package com.example.hotelsearch.api;

import com.example.hotelsearch.model.ComparisonOperator;
import com.example.hotelsearch.model.Constraint;
import com.example.hotelsearch.model.Constraint.BooleanValue;
import com.example.hotelsearch.model.Constraint.NumericValue;
import com.example.hotelsearch.model.ConstraintField;
import com.example.hotelsearch.model.SearchCriteria;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashSet;

final class SearchRequestParser {
    private SearchRequestParser() {
    }

    static SearchCriteria parse(HotelSearchRequest request) {
        String city = request.city();
        if (city == null || city.isBlank()) {
            throw new IllegalArgumentException("city must be a nonblank string");
        }
        if (request.constraints() == null) {
            throw new IllegalArgumentException("constraints must be an array");
        }

        var constraints = new ArrayList<Constraint>();
        var ids = new HashSet<String>();
        for (var item : request.constraints()) {
            try {
                var constraint = parseConstraint(item);
                if (!ids.add(constraint.id())) {
                    throw new IllegalArgumentException("duplicate constraint ID: " + constraint.id());
                }
                constraints.add(constraint);
            } catch (IllegalArgumentException error) {
                throw new IllegalArgumentException(
                        "constraints[" + constraints.size() + "]: " + error.getMessage(), error);
            }
        }
        return new SearchCriteria(city.strip(), constraints);
    }

    private static Constraint parseConstraint(SearchConstraint item) {
        if (item == null) {
            throw new IllegalArgumentException("must be a JSON object");
        }
        if (item.id() == null || item.id().isBlank()) {
            throw new IllegalArgumentException("id must be a nonblank string");
        }
        var field = item.field();
        var operator = item.operator();
        if (field == null || operator == null) {
            throw new IllegalArgumentException("field and operator are required");
        }
        var value = item.value();
        if (value == null || value.isNull()) {
            throw new IllegalArgumentException("value is required");
        }

        Constraint.Value parsedValue = switch (field) {
            case NIGHTLY_PRICE, GUEST_RATING -> {
                if (!value.isNumber()) {
                    throw new IllegalArgumentException("value must be a JSON number");
                }
                BigDecimal number = value.decimalValue();
                if (number.signum() < 0 || (field == ConstraintField.GUEST_RATING
                        && number.compareTo(BigDecimal.valueOf(5)) > 0)) {
                    throw new IllegalArgumentException(field == ConstraintField.GUEST_RATING
                            ? "guestRating must be between 0 and 5" : "nightlyPrice must be nonnegative");
                }
                yield new NumericValue(number);
            }
            case FREE_WIFI, PARKING, BREAKFAST, FREE_CANCELLATION -> {
                if (operator != ComparisonOperator.EQ || !value.isBoolean()) {
                    throw new IllegalArgumentException(field.apiName() + " requires EQ and a JSON boolean value");
                }
                yield new BooleanValue(value.booleanValue());
            }
        };
        return new Constraint(item.id(), field, operator, parsedValue);
    }
}
