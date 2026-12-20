package com.example.hotelsearch.fault;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.core.io.ByteArrayResource;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.params.provider.Arguments.arguments;

class FaultScenarioRepositoryTest {
    private static final Set<String> HOTEL_IDS = Set.of("boston-01", "boston-02");
    private static final String SCENARIO = """
            {"id":"SAMPLE","description":"Example scenario","attempts":{"1":[],"2":[]}}
            """;
    private static final String COMPLETE_FAILURE = """
            {"service":"RATINGS","hotelScope":"ALL_HOTELS"}
            """;

    @Test
    void loadsOnceAndReturnsImmutableScenariosByExactId() {
        String json = oneFailure("""
                {"service":"PRICING","hotelScope":"SELECTED_HOTELS","hotelIds":["boston-01","boston-02"]}
                """);
        AtomicInteger reads = new AtomicInteger();
        ByteArrayResource input = new ByteArrayResource(json.getBytes(StandardCharsets.UTF_8), "test scenarios") {
            @Override
            public InputStream getInputStream() throws IOException {
                reads.incrementAndGet();
                return super.getInputStream();
            }
        };
        FaultScenarioRepository repository = new FaultScenarioRepository(input, HOTEL_IDS::contains);
        FaultScenario scenario = repository.findById("SAMPLE").orElseThrow();
        List<FailureDefinition> failures = scenario.attempts().get("1");
        assertEquals(new FailureDefinition(DependencyService.PRICING, HotelScope.SELECTED_HOTELS,
                List.of("boston-01", "boston-02")), failures.getFirst());
        assertSame(scenario, repository.findById("SAMPLE").orElseThrow());
        assertTrue(repository.findById("sample").isEmpty());
        assertTrue(repository.findById("UNKNOWN").isEmpty());
        assertEquals(1, reads.get());
        assertThrows(UnsupportedOperationException.class, () -> scenario.attempts().clear());
        assertThrows(UnsupportedOperationException.class, failures::clear);
        assertThrows(UnsupportedOperationException.class, failures.getFirst().hotelIds()::clear);
    }

    @ParameterizedTest(name = "{1}")
    @MethodSource("invalidConfigurations")
    void rejectsInvalidConfiguration(String json, String expectedMessage) {
        ByteArrayResource input = new ByteArrayResource(json.getBytes(StandardCharsets.UTF_8), "test scenarios");
        IllegalStateException error = assertThrows(IllegalStateException.class,
                () -> new FaultScenarioRepository(input, HOTEL_IDS::contains));
        assertTrue(error.getMessage().contains("test scenarios"), error::getMessage);
        assertTrue(error.getMessage().contains(expectedMessage), error::getMessage);
    }

    private static Stream<Arguments> invalidConfigurations() {
        return Stream.of(
                arguments("{}", "scenarios: must be an array"),
                arguments("{\"scenarios\":null}", "scenarios: must be an array"),
                arguments(configuration("null"), "scenarios[0]: must be an object"),
                arguments(configuration(SCENARIO.replace("\"id\":\"SAMPLE\",", "")), "scenarios[0].id"),
                arguments(configuration(SCENARIO.replace("\"SAMPLE\"", "\"  \"")), "scenarios[0].id"),
                arguments(configuration(SCENARIO, SCENARIO), "duplicate scenario ID 'SAMPLE'"),
                arguments(configuration(SCENARIO.replace("\"description\":\"Example scenario\",", "")),
                        "scenario 'SAMPLE'.description"),
                arguments(configuration(SCENARIO.replace("Example scenario", " ")), "scenario 'SAMPLE'.description"),
                arguments(configuration(SCENARIO.replace("\"Example scenario\"", "42")), "description"),
                arguments(configuration("{\"id\":\"SAMPLE\",\"description\":\"Example scenario\"}"),
                        "scenario 'SAMPLE'.attempts: must define attempts 1 and 2"),
                arguments(withAttempts("{\"1\":[]}"), "scenario 'SAMPLE'.attempts[2]: attempt is required"),
                arguments(withAttempts("{\"2\":[]}"), "scenario 'SAMPLE'.attempts[1]: attempt is required"),
                arguments(withAttempts("{\"1\":[],\"2\":[],\"3\":[]}"), "unsupported attempt '3'"),
                arguments(withAttempts("{\"01\":[],\"2\":[]}"), "unsupported attempt '01'"),
                arguments(withAttempts("{\"1\":null,\"2\":[]}"), "scenario 'SAMPLE'.attempts[1]: must be an array"),
                arguments(oneFailure("null"), "scenario 'SAMPLE'.attempts[1][0]: failure definition must be an object"),
                arguments(oneFailure("{\"hotelScope\":\"ALL_HOTELS\"}"), "attempts[1][0].service"),
                arguments(oneFailure(COMPLETE_FAILURE.replace("RATINGS", "RECOMMENDATIONS")), "RECOMMENDATIONS"),
                arguments(oneFailure(COMPLETE_FAILURE.replace("\"RATINGS\"", "0")), "service"),
                arguments(oneFailure(COMPLETE_FAILURE.replace("ALL_HOTELS", "SOME_HOTELS")), "SOME_HOTELS"),
                arguments(oneFailure("{\"service\":\"RATINGS\"}"), "attempts[1][0].hotelScope"),
                arguments(oneFailure(COMPLETE_FAILURE.replace("ALL_HOTELS", "SELECTED_HOTELS")),
                        "attempts[1][0].hotelIds: must be a nonempty array for SELECTED_HOTELS"),
                arguments(oneFailure(selectedHotels("[]")), "must be a nonempty array for SELECTED_HOTELS"),
                arguments(oneFailure(selectedHotels("null")), "hotelIds must be an array when present"),
                arguments(oneFailure(selectedHotels("[null]")), "hotelIds[0] must be a string"),
                arguments(oneFailure(selectedHotels("[\" \\t\"]")), "hotel ID must be nonblank"),
                arguments(oneFailure(selectedHotels("[\"boston-99\"]")), "hotelIds[0]: unknown hotel ID 'boston-99'"),
                arguments(oneFailure(selectedHotels("[\"boston-01\",\"boston-01\"]")),
                        "hotelIds[1]: duplicate hotel ID 'boston-01'"),
                arguments(oneFailure(selectedHotels("[]").replace("SELECTED_HOTELS", "ALL_HOTELS")),
                        "hotelIds: must be omitted for ALL_HOTELS"),
                arguments(oneFailure(selectedHotels("null").replace("SELECTED_HOTELS", "ALL_HOTELS")),
                        "hotelIds must be an array when present"),
                arguments(oneFailure(COMPLETE_FAILURE + "," + selectedHotels("[\"boston-01\"]")),
                        "attempts[1][1].service: duplicate dependency service RATINGS"),
                arguments("{\"scenarios\":[", "end-of-input"),
                arguments(configuration(SCENARIO) + "{}", "Trailing token"),
                arguments("{\"scenarios\":[],\"unexpected\":true}", "Unrecognized field \"unexpected\""),
                arguments(oneFailure("{\"service\":\"RATINGS\",\"hotelScope\":\"ALL_HOTELS\",\"reason\":\"timeout\"}"),
                        "Unrecognized field \"reason\""),
                arguments(withAttempts("{\"1\":[],\"1\":[],\"2\":[]}"), "Duplicate field '1'"),
                arguments(oneFailure("{\"service\":\"RATINGS\",\"service\":\"AMENITIES\",\"hotelScope\":\"ALL_HOTELS\"}"),
                        "Duplicate field 'service'"));
    }

    private static String configuration(String... scenarios) {
        return "{\"scenarios\":[" + String.join(",", scenarios) + "]}";
    }

    private static String withAttempts(String attempts) {
        return configuration("""
                {"id":"SAMPLE","description":"Example scenario","attempts":%s}
                """.formatted(attempts));
    }

    private static String oneFailure(String failure) {
        return withAttempts("{\"1\":[" + failure + "],\"2\":[]}");
    }

    private static String selectedHotels(String hotelIds) {
        return """
                {"service":"RATINGS","hotelScope":"SELECTED_HOTELS","hotelIds":%s}
                """.formatted(hotelIds);
    }
}
