package com.example.hotelsearch.service.mock;

import com.example.hotelsearch.fault.DependencyService;
import com.example.hotelsearch.fault.ExperimentContext;
import com.example.hotelsearch.fault.FaultInjector;
import com.example.hotelsearch.fault.FaultScenarioRepository;
import com.example.hotelsearch.service.AmenitiesService;
import com.example.hotelsearch.service.CancellationService;
import com.example.hotelsearch.service.DependencyResult;
import com.example.hotelsearch.service.InventoryService;
import com.example.hotelsearch.service.PricingService;
import com.example.hotelsearch.service.RatingsService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Lazy;
import org.springframework.core.io.ClassPathResource;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

@Configuration(proxyBeanMethods = false)
class MockServices {
    @Bean
    HotelCatalog hotelCatalog(ObjectMapper mapper) throws IOException {
        return new HotelCatalog(mapper);
    }

    @Bean
    @Lazy(false)
    FaultScenarioRepository faultScenarioRepository(HotelCatalog catalog) {
        return new FaultScenarioRepository(new ClassPathResource("fault-scenarios.json"), catalog::containsHotelId);
    }

    @Bean
    InventoryService inventoryService(HotelCatalog catalog, FaultInjector injector) {
        return (city, context) -> execute(catalog, injector, context, DependencyService.INVENTORY,
                catalog.findHotelIdsByCity(city), HotelCatalog.Entry::inventoryHotel);
    }

    @Bean
    PricingService pricingService(HotelCatalog catalog, FaultInjector injector) {
        return (ids, context) -> execute(catalog, injector, context, DependencyService.PRICING,
                ids, HotelCatalog.Entry::nightlyPrice);
    }

    @Bean
    RatingsService ratingsService(HotelCatalog catalog, FaultInjector injector) {
        return (ids, context) -> execute(catalog, injector, context, DependencyService.RATINGS,
                ids, HotelCatalog.Entry::guestRating);
    }

    @Bean
    AmenitiesService amenitiesService(HotelCatalog catalog, FaultInjector injector) {
        return (ids, context) -> execute(catalog, injector, context, DependencyService.AMENITIES,
                ids, HotelCatalog.Entry::amenities);
    }

    @Bean
    CancellationService cancellationService(HotelCatalog catalog, FaultInjector injector) {
        return (ids, context) -> execute(catalog, injector, context, DependencyService.CANCELLATION,
                ids, HotelCatalog.Entry::freeCancellation);
    }

    private static <T> DependencyResult<T> execute(HotelCatalog catalog, FaultInjector injector, ExperimentContext context,
                                                   DependencyService service, List<String> hotelIds,
                                                   Function<HotelCatalog.Entry, T> projection) {
        Set<String> affected = injector.evaluate(context, service, Set.copyOf(hotelIds)).affectedHotelIds();
        List<String> unaffected = hotelIds.stream().filter(id -> !affected.contains(id)).toList();
        Map<String, T> available = unaffected.isEmpty() ? Map.of() : catalog.project(unaffected, projection);
        return new DependencyResult<>(service, available, affected);
    }
}
