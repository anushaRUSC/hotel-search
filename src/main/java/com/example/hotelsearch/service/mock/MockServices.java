package com.example.hotelsearch.service.mock;

import com.example.hotelsearch.service.AmenitiesService;
import com.example.hotelsearch.service.CancellationService;
import com.example.hotelsearch.service.InventoryService;
import com.example.hotelsearch.service.PricingService;
import com.example.hotelsearch.service.RatingsService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.io.IOException;

@Configuration(proxyBeanMethods = false)
class MockServices {
    @Bean
    HotelCatalog hotelCatalog(ObjectMapper mapper) throws IOException {
        return new HotelCatalog(mapper);
    }

    @Bean
    InventoryService inventoryService(HotelCatalog catalog) {
        return catalog::findByCity;
    }

    @Bean
    PricingService pricingService(HotelCatalog catalog) {
        return ids -> catalog.project(ids, HotelCatalog.Entry::nightlyPrice);
    }

    @Bean
    RatingsService ratingsService(HotelCatalog catalog) {
        return ids -> catalog.project(ids, HotelCatalog.Entry::guestRating);
    }

    @Bean
    AmenitiesService amenitiesService(HotelCatalog catalog) {
        return ids -> catalog.project(ids, HotelCatalog.Entry::amenities);
    }

    @Bean
    CancellationService cancellationService(HotelCatalog catalog) {
        return ids -> catalog.project(ids, HotelCatalog.Entry::freeCancellation);
    }
}
