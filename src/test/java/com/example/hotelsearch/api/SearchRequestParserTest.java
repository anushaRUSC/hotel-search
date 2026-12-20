package com.example.hotelsearch.api;

import com.example.hotelsearch.model.ComparisonOperator;
import com.example.hotelsearch.model.Constraint;
import com.example.hotelsearch.model.Constraint.BooleanValue;
import com.example.hotelsearch.model.Constraint.NumericValue;
import com.example.hotelsearch.model.ConstraintField;
import com.fasterxml.jackson.databind.node.BooleanNode;
import com.fasterxml.jackson.databind.node.DecimalNode;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class SearchRequestParserTest {
    @Test
    void preservesConstraintIdsAndConvertsValues() {
        var value = new BigDecimal("111.99999999999999999999");
        var price = new SearchConstraint(" C1 ", ConstraintField.NIGHTLY_PRICE,
                ComparisonOperator.LT, DecimalNode.valueOf(value));
        var parking = new SearchConstraint("C1", ConstraintField.PARKING,
                ComparisonOperator.EQ, BooleanNode.FALSE);

        var criteria = SearchRequestParser.parse(new HotelSearchRequest(" Austin ", List.of(price, parking)));

        assertEquals("Austin", criteria.city());
        assertEquals(List.of(
                new Constraint(" C1 ", ConstraintField.NIGHTLY_PRICE, ComparisonOperator.LT, new NumericValue(value)),
                new Constraint("C1", ConstraintField.PARKING, ComparisonOperator.EQ, new BooleanValue(false))),
                criteria.constraints());
    }

    @Test
    void rejectsDuplicateConstraintIds() {
        var constraint = new SearchConstraint("wifi", ConstraintField.FREE_WIFI,
                ComparisonOperator.EQ, BooleanNode.TRUE);
        var request = new HotelSearchRequest("Austin", List.of(constraint, constraint));
        assertThrows(IllegalArgumentException.class, () -> SearchRequestParser.parse(request));
    }
}
