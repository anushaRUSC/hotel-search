package com.example.hotelsearch.verification;

import com.example.hotelsearch.model.ComparisonOperator;
import com.example.hotelsearch.model.Constraint;
import com.example.hotelsearch.model.Constraint.BooleanValue;
import com.example.hotelsearch.model.Constraint.NumericValue;
import com.example.hotelsearch.model.ConstraintField;
import com.example.hotelsearch.model.Hotel;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import static com.example.hotelsearch.model.ComparisonOperator.EQ;
import static com.example.hotelsearch.model.ComparisonOperator.GTE;
import static com.example.hotelsearch.model.ComparisonOperator.LT;
import static com.example.hotelsearch.model.ConstraintField.BREAKFAST;
import static com.example.hotelsearch.model.ConstraintField.FREE_CANCELLATION;
import static com.example.hotelsearch.model.ConstraintField.FREE_WIFI;
import static com.example.hotelsearch.model.ConstraintField.GUEST_RATING;
import static com.example.hotelsearch.model.ConstraintField.NIGHTLY_PRICE;
import static com.example.hotelsearch.model.ConstraintField.PARKING;
import static com.example.hotelsearch.verification.VerificationState.SATISFIED;
import static com.example.hotelsearch.verification.VerificationState.UNVERIFIED;
import static com.example.hotelsearch.verification.VerificationState.VIOLATED;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.params.provider.Arguments.arguments;

class ConstraintVerificationEngineTest {
    private static final Constraint PRICE_LIMIT = numeric(NIGHTLY_PRICE, LT, "200");
    private static final Constraint MINIMUM_RATING = numeric(GUEST_RATING, GTE, "4");
    private static final Constraint REQUIRES_WIFI = new Constraint(FREE_WIFI, EQ, new BooleanValue(true));
    private static final List<Constraint> CONSTRAINTS = List.of(PRICE_LIMIT, MINIMUM_RATING, REQUIRES_WIFI);

    private final ConstraintVerificationEngine engine = new ConstraintVerificationEngine();

    @ParameterizedTest
    @CsvSource({
            "EQ, VIOLATED, SATISFIED, VIOLATED",
            "LT, SATISFIED, VIOLATED, VIOLATED",
            "LTE, SATISFIED, SATISFIED, VIOLATED",
            "GT, VIOLATED, VIOLATED, SATISFIED",
            "GTE, VIOLATED, SATISFIED, SATISFIED"
    })
    void verifiesBothNumericFieldsBelowAtAndAboveTheBoundary(ComparisonOperator operator,
            VerificationState below, VerificationState equal, VerificationState above) {
        for (ConstraintField field : List.of(NIGHTLY_PRICE, GUEST_RATING)) {
            Constraint constraint = numeric(field, operator, "4");
            assertState(below, numericHotel(field, "3.99"), constraint);
            assertState(equal, numericHotel(field, "4"), constraint);
            assertState(above, numericHotel(field, "4.01"), constraint);
        }
    }

    @ParameterizedTest
    @EnumSource(value = ConstraintField.class, names = {"NIGHTLY_PRICE", "GUEST_RATING"})
    void preservesDecimalPrecisionScaleEqualityZeroAndMissingValues(ConstraintField field) {
        assertState(SATISFIED, numericHotel(field, "3.99999999999999999999"), numeric(field, LT, "4"));
        assertState(SATISFIED, numericHotel(field, "4.000"), numeric(field, EQ, "4.0"));
        assertState(SATISFIED, numericHotel(field, "0"), numeric(field, EQ, "0.00"));
        assertState(VIOLATED, numericHotel(field, "0"), numeric(field, GTE, "4"));
        assertState(UNVERIFIED, hotel(null, null, null), numeric(field, EQ, "0"));
    }

    @ParameterizedTest
    @EnumSource(value = ConstraintField.class, names = {"FREE_WIFI", "PARKING", "BREAKFAST", "FREE_CANCELLATION"})
    void verifiesBothBooleanValuesAndMissingData(ConstraintField field) {
        Constraint expectsTrue = new Constraint(field, EQ, new BooleanValue(true));
        Constraint expectsFalse = new Constraint(field, EQ, new BooleanValue(false));
        Hotel observedTrue = booleanHotel(field, true);
        Hotel observedFalse = booleanHotel(field, false);
        Hotel missing = booleanHotel(field, null);

        assertState(SATISFIED, observedTrue, expectsTrue);
        assertState(VIOLATED, observedFalse, expectsTrue);
        assertState(VIOLATED, observedTrue, expectsFalse);
        assertState(SATISFIED, observedFalse, expectsFalse);
        assertState(UNVERIFIED, missing, expectsTrue);
        assertState(UNVERIFIED, missing, expectsFalse);
    }

    @ParameterizedTest
    @MethodSource("uniformOutcomes")
    void evaluatesEveryConstraintWhenAllHaveTheSameState(Hotel hotel, VerificationState state) {
        HotelVerificationResult result = engine.verify(hotel, CONSTRAINTS);

        assertEquals("boston-01", result.hotelId());
        assertSame(hotel, result.hotel());
        assertEquals(List.of(new ConstraintVerification(PRICE_LIMIT, state), new ConstraintVerification(MINIMUM_RATING, state),
                new ConstraintVerification(REQUIRES_WIFI, state)), result.constraintVerifications());
    }

    private static Stream<Arguments> uniformOutcomes() {
        return Stream.of(
                arguments(hotel(new BigDecimal("119"), new BigDecimal("4.1"), true), SATISFIED),
                arguments(hotel(new BigDecimal("250"), new BigDecimal("3.5"), false), VIOLATED),
                arguments(hotel(null, null, null), UNVERIFIED));
    }

    @Test
    void preservesOrderAndMultiplicityWithContradictoryAndUnavailableConstraints() {
        Hotel hotel = hotel(new BigDecimal("119"), null, true);
        Constraint priceFloor = numeric(NIGHTLY_PRICE, GTE, "200");
        List<Constraint> requested = List.of(priceFloor, MINIMUM_RATING, REQUIRES_WIFI, PRICE_LIMIT, PRICE_LIMIT);

        List<ConstraintVerification> actual = engine.verify(hotel, requested).constraintVerifications();

        assertEquals(List.of(
                new ConstraintVerification(priceFloor, VIOLATED),
                new ConstraintVerification(MINIMUM_RATING, UNVERIFIED),
                new ConstraintVerification(REQUIRES_WIFI, SATISFIED),
                new ConstraintVerification(PRICE_LIMIT, SATISFIED),
                new ConstraintVerification(PRICE_LIMIT, SATISFIED)), actual);
        for (int index = 0; index < requested.size(); index++) {
            assertSame(requested.get(index), actual.get(index).constraint());
        }
    }

    @Test
    void returnsAnEmptyListForACityOnlySearch() {
        Hotel hotel = hotel(new BigDecimal("119"), null, true);
        assertEquals(new HotelVerificationResult(hotel, List.of()), engine.verify(hotel, List.of()));
    }

    @Test
    void repeatedEvaluationsPreserveInputsAndReturnAnImmutableList() {
        Hotel hotel = hotel(new BigDecimal("119"), null, true);
        List<Constraint> requested = new ArrayList<>(CONSTRAINTS);

        HotelVerificationResult first = engine.verify(hotel, requested);
        HotelVerificationResult second = engine.verify(hotel, requested);

        assertEquals(first, second);
        assertEquals(hotel(new BigDecimal("119"), null, true), hotel);
        assertEquals(CONSTRAINTS, requested);
        requested.clear();
        assertEquals(CONSTRAINTS, first.constraintVerifications().stream().map(ConstraintVerification::constraint).toList());
        assertThrows(UnsupportedOperationException.class, first.constraintVerifications()::clear);
    }

    @Test
    void rejectsInvalidConstraintDefinitionsAtConstruction() {
        assertThrows(IllegalArgumentException.class, () -> new Constraint(null, EQ, new BooleanValue(true)));
        assertThrows(IllegalArgumentException.class, () -> new Constraint(FREE_WIFI, null, new BooleanValue(true)));
        assertThrows(IllegalArgumentException.class, () -> new Constraint(FREE_WIFI, EQ, null));
        assertThrows(IllegalArgumentException.class, () -> new Constraint(NIGHTLY_PRICE, EQ, new BooleanValue(false)));
        assertThrows(IllegalArgumentException.class, () -> new Constraint(NIGHTLY_PRICE, EQ, new NumericValue(null)));
        assertThrows(IllegalArgumentException.class, () -> new Constraint(FREE_WIFI, EQ, new NumericValue(BigDecimal.ZERO)));
        assertThrows(IllegalArgumentException.class, () -> new Constraint(PARKING, LT, new BooleanValue(true)));
        assertThrows(IllegalArgumentException.class, () -> numeric(NIGHTLY_PRICE, EQ, "-0.01"));
        assertThrows(IllegalArgumentException.class, () -> numeric(GUEST_RATING, EQ, "5.01"));
    }

    private void assertState(VerificationState state, Hotel hotel, Constraint constraint) {
        assertEquals(List.of(new ConstraintVerification(constraint, state)), engine.verify(hotel, List.of(constraint))
                .constraintVerifications());
    }

    private static Constraint numeric(ConstraintField field, ComparisonOperator operator, String value) {
        return new Constraint(field, operator, new NumericValue(new BigDecimal(value)));
    }

    private static Hotel numericHotel(ConstraintField field, String value) {
        BigDecimal number = new BigDecimal(value);
        return hotel(field == NIGHTLY_PRICE ? number : null, field == GUEST_RATING ? number : null, null);
    }

    private static Hotel booleanHotel(ConstraintField field, Boolean value) {
        return new Hotel("boston-01", "Lantern Quay Inn", "Boston", null, null,
                field == FREE_WIFI ? value : null, field == PARKING ? value : null,
                field == BREAKFAST ? value : null, field == FREE_CANCELLATION ? value : null);
    }

    private static Hotel hotel(BigDecimal price, BigDecimal rating, Boolean freeWifi) {
        return new Hotel("boston-01", "Lantern Quay Inn", "Boston", price, rating, freeWifi, null, null, null);
    }
}
