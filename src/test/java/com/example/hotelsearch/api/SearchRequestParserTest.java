package com.example.hotelsearch.api;

import com.example.hotelsearch.model.ComparisonOperator;
import com.example.hotelsearch.model.Constraint;
import com.example.hotelsearch.model.Constraint.BooleanValue;
import com.example.hotelsearch.model.Constraint.NumericValue;
import com.example.hotelsearch.model.ConstraintField;
import com.example.hotelsearch.model.SearchCriteria;
import com.fasterxml.jackson.databind.node.BooleanNode;
import com.fasterxml.jackson.databind.node.DecimalNode;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class SearchRequestParserTest {
    @Test
    void preservesConstraintOrderAndConvertsValues() {
        BigDecimal value = new BigDecimal("111.99999999999999999999");
        SearchConstraint upperPrice = new SearchConstraint(ConstraintField.NIGHTLY_PRICE,
                ComparisonOperator.LT, DecimalNode.valueOf(value));
        SearchConstraint parking = new SearchConstraint(ConstraintField.PARKING,
                ComparisonOperator.EQ, BooleanNode.FALSE);
        SearchConstraint lowerPrice = new SearchConstraint(ConstraintField.NIGHTLY_PRICE,
                ComparisonOperator.GTE, DecimalNode.valueOf(BigDecimal.ZERO));

        SearchCriteria criteria = SearchRequestParser.parse(
                new HotelSearchRequest(" Austin ", List.of(upperPrice, parking, lowerPrice)));

        assertEquals("Austin", criteria.city());
        assertEquals(List.of(
                new Constraint(ConstraintField.NIGHTLY_PRICE, ComparisonOperator.LT, new NumericValue(value)),
                new Constraint(ConstraintField.PARKING, ComparisonOperator.EQ, new BooleanValue(false)),
                new Constraint(ConstraintField.NIGHTLY_PRICE, ComparisonOperator.GTE, new NumericValue(BigDecimal.ZERO))),
                criteria.constraints());
    }
}
