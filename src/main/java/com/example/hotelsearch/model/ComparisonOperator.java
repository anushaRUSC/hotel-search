package com.example.hotelsearch.model;

import com.fasterxml.jackson.annotation.JsonCreator;

public enum ComparisonOperator {
    EQ, LT, LTE, GT, GTE;

    @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
    public static ComparisonOperator fromApiName(String name) {
        return valueOf(name);
    }

    boolean matches(int comparison) {
        return switch (this) {
            case EQ -> comparison == 0;
            case LT -> comparison < 0;
            case LTE -> comparison <= 0;
            case GT -> comparison > 0;
            case GTE -> comparison >= 0;
        };
    }
}
