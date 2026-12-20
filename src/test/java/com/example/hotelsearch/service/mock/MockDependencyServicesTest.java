package com.example.hotelsearch.service.mock;

import com.example.hotelsearch.fault.DependencyService;
import com.example.hotelsearch.fault.ExperimentContext;
import com.example.hotelsearch.fault.FaultInjector;
import com.example.hotelsearch.fault.FaultScenarioRepository;
import com.example.hotelsearch.service.AmenitiesService.Amenities;
import com.example.hotelsearch.service.CancellationService;
import com.example.hotelsearch.service.DependencyResult;
import com.example.hotelsearch.service.DependencyStatus;
import com.example.hotelsearch.service.PricingService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.core.io.ByteArrayResource;

import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import static com.example.hotelsearch.service.DependencyStatus.FAILURE;
import static com.example.hotelsearch.service.DependencyStatus.PARTIAL_FAILURE;
import static com.example.hotelsearch.service.DependencyStatus.SUCCESS;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.only;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class MockDependencyServicesTest {
    private static final List<String> BOSTON_IDS = IntStream.rangeClosed(1, 10)
            .mapToObj(number -> "boston-%02d".formatted(number)).toList();
    private static final Set<String> SELECTED = Set.of("boston-01", "boston-03");
    private static final MockServices SERVICES = new MockServices();
    private static HotelCatalog original;
    private static FaultScenarioRepository scenarios;

    @BeforeAll
    static void loadFixtures() throws IOException {
        ObjectMapper mapper = new ObjectMapper();
        original = new HotelCatalog(mapper);
        Map<String, List<Map<String, Object>>> configuration = Map.of("scenarios", List.of(
                scenario("NO_FAILURE", List.of()),
                scenario("COMPLETE", failures("ALL_HOTELS", List.of())),
                scenario("PARTIAL", failures("SELECTED_HOTELS", List.of("boston-01", "boston-03"))),
                scenario("ALL_BOSTON", failures("SELECTED_HOTELS", BOSTON_IDS)),
                scenario("ONLY_AUSTIN", failures("SELECTED_HOTELS", List.of("austin-01"))),
                scenario("ONLY_RATINGS", List.of(Map.of("service", "RATINGS", "hotelScope", "ALL_HOTELS"))),
                scenario("ONLY_PRICING", List.of(Map.of("service", "PRICING", "hotelScope", "ALL_HOTELS")))));
        scenarios = new FaultScenarioRepository(new ByteArrayResource(mapper.writeValueAsBytes(configuration)),
                original::containsHotelId);
    }

    @ParameterizedTest(name = "{0} / {1} / {2}")
    @MethodSource("calls")
    void evaluatesOnceAndReadsOnlyUnaffectedHotels(DependencyService service, String scenarioId, String city,
                                                    DependencyStatus status, Set<String> affected) {
        HotelCatalog catalog = spy(original);
        FaultInjector injector = spy(new FaultInjector(scenarios));
        ExperimentContext context = new ExperimentContext(scenarioId, 1);
        List<String> requested = city.equals("Boston") ? BOSTON_IDS : List.of();
        List<String> unaffected = requested.stream().filter(id -> !affected.contains(id)).toList();

        DependencyResult<?> result = call(service, catalog, injector, city, requested, context);

        assertEquals(service, result.service());
        assertEquals(status, result.status());
        assertEquals(affected, result.unavailableHotelIds());
        assertEquals(expectedProjection(service, unaffected), result.availableData());
        verify(injector, only()).evaluate(context, service, Set.copyOf(requested));
        if (unaffected.isEmpty()) {
            verify(catalog, never()).project(anyList(), any());
        } else {
            verify(catalog).project(anyList(), any());
            verify(catalog).project(eq(unaffected), any());
        }
    }

    @Test
    void preservesZeroAndFalseWhileKeepingNaturalAbsenceSeparateFromFaults() throws IOException {
        ObjectMapper mapper = mock(ObjectMapper.class);
        when(mapper.readValue(any(InputStream.class), eq(HotelCatalog.Entry[].class))).thenReturn(new HotelCatalog.Entry[]{
                new HotelCatalog.Entry("boston-01", "Zero and False", "Boston", BigDecimal.ZERO, null,
                        new Amenities(false, null, false), false),
                new HotelCatalog.Entry("boston-02", "Missing", "Boston", null, null, null, null)
        });
        HotelCatalog catalog = new HotelCatalog(mapper);
        FaultInjector injector = new FaultInjector(scenarios);
        List<String> ids = List.of("boston-01", "boston-02");
        PricingService pricing = SERVICES.pricingService(catalog, injector);
        CancellationService cancellation = SERVICES.cancellationService(catalog, injector);
        DependencyResult<BigDecimal> healthyPrice = pricing.findNightlyPrices(ids, ExperimentContext.NO_FAILURE);
        assertEquals(new DependencyResult<>(DependencyService.PRICING, Map.of("boston-01", BigDecimal.ZERO), Set.of()), healthyPrice);
        DependencyResult<BigDecimal> naturallyMissing = pricing.findNightlyPrices(List.of("boston-02"),
                ExperimentContext.NO_FAILURE);
        assertEquals(new DependencyResult<>(DependencyService.PRICING, Map.of(), Set.of()), naturallyMissing);
        assertEquals(SUCCESS, naturallyMissing.status());
        assertEquals(Map.of("boston-01", false), cancellation.findFreeCancellation(ids, ExperimentContext.NO_FAILURE).availableData());
        assertEquals(Map.of("boston-01", new Amenities(false, null, false)),
                SERVICES.amenitiesService(catalog, injector).findAmenities(ids, ExperimentContext.NO_FAILURE).availableData());

        DependencyResult<BigDecimal> failed = pricing.findNightlyPrices(ids, new ExperimentContext("PARTIAL", 1));
        assertEquals(FAILURE, failed.status());
        assertEquals(Map.of(), failed.availableData());
        assertEquals(Set.of("boston-01"), failed.unavailableHotelIds());
        assertEquals(healthyPrice, pricing.findNightlyPrices(ids, ExperimentContext.NO_FAILURE));
    }

    private static Stream<Arguments> calls() {
        return Arrays.stream(DependencyService.values()).flatMap(service -> Stream.of(
                Arguments.of(service, "NO_FAILURE", "Boston", SUCCESS, Set.of()),
                Arguments.of(service, "COMPLETE", "Boston", FAILURE, Set.copyOf(BOSTON_IDS)),
                Arguments.of(service, "PARTIAL", "Boston", PARTIAL_FAILURE, SELECTED),
                Arguments.of(service, service == DependencyService.RATINGS ? "ONLY_PRICING" : "ONLY_RATINGS", "Boston", SUCCESS, Set.of()),
                Arguments.of(service, "ALL_BOSTON", "Boston", FAILURE, Set.copyOf(BOSTON_IDS)),
                Arguments.of(service, "ONLY_AUSTIN", "Boston", SUCCESS, Set.of()),
                Arguments.of(service, "COMPLETE", "Unknown", SUCCESS, Set.of())));
    }

    private static DependencyResult<?> call(DependencyService service, HotelCatalog catalog, FaultInjector injector,
                                             String city, List<String> requested, ExperimentContext context) {
        return switch (service) {
            case INVENTORY -> SERVICES.inventoryService(catalog, injector).findByCity(city, context);
            case PRICING -> SERVICES.pricingService(catalog, injector).findNightlyPrices(requested, context);
            case RATINGS -> SERVICES.ratingsService(catalog, injector).findGuestRatings(requested, context);
            case AMENITIES -> SERVICES.amenitiesService(catalog, injector).findAmenities(requested, context);
            case CANCELLATION -> SERVICES.cancellationService(catalog, injector).findFreeCancellation(requested, context);
        };
    }

    private static Map<String, ?> expectedProjection(DependencyService service, List<String> requested) {
        return switch (service) {
            case INVENTORY -> original.project(requested, HotelCatalog.Entry::inventoryHotel);
            case PRICING -> original.project(requested, HotelCatalog.Entry::nightlyPrice);
            case RATINGS -> original.project(requested, HotelCatalog.Entry::guestRating);
            case AMENITIES -> original.project(requested, HotelCatalog.Entry::amenities);
            case CANCELLATION -> original.project(requested, HotelCatalog.Entry::freeCancellation);
        };
    }

    private static Map<String, Object> scenario(String id, List<Map<String, Object>> failures) {
        return Map.of("id", id, "description", id, "attempts", Map.of("1", failures, "2", List.of()));
    }

    private static List<Map<String, Object>> failures(String scope, List<String> hotelIds) {
        return Arrays.stream(DependencyService.values()).<Map<String, Object>>map(service -> hotelIds.isEmpty()
                ? Map.of("service", service, "hotelScope", scope)
                : Map.of("service", service, "hotelScope", scope, "hotelIds", hotelIds)).toList();
    }
}
