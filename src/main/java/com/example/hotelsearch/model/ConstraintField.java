package com.example.hotelsearch.model;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;

import java.util.function.Function;

public enum ConstraintField {
    NIGHTLY_PRICE("nightlyPrice", Hotel::nightlyPrice),
    GUEST_RATING("guestRating", Hotel::guestRating),
    FREE_WIFI("freeWifi", Hotel::freeWifi),
    PARKING("parking", Hotel::parking),
    BREAKFAST("breakfast", Hotel::breakfast),
    FREE_CANCELLATION("freeCancellation", Hotel::freeCancellation);

    private final String apiName;
    private final Function<Hotel, Object> read;

    ConstraintField(String apiName, Function<Hotel, Object> read) {
        this.apiName = apiName;
        this.read = read;
    }

    @JsonValue
    public String apiName() {
        return apiName;
    }

    @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
    public static ConstraintField fromApiName(String name) {
        for (ConstraintField field : values()) {
            if (field.apiName.equals(name)) {
                return field;
            }
        }
        throw new IllegalArgumentException("Unknown constraint field: " + name);
    }

    Object read(Hotel hotel) {
        return read.apply(hotel);
    }
}
