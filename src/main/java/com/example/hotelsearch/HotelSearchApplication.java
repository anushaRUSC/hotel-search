package com.example.hotelsearch;

import com.example.hotelsearch.search.SearchOrchestrator;
import com.example.hotelsearch.service.AmenitiesService;
import com.example.hotelsearch.service.CancellationService;
import com.example.hotelsearch.service.InventoryService;
import com.example.hotelsearch.service.PricingService;
import com.example.hotelsearch.service.RatingsService;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;

@SpringBootApplication
public class HotelSearchApplication {
    public static void main(String[] args) {
        SpringApplication.run(HotelSearchApplication.class, args);
    }

    @Bean
    SearchOrchestrator searchOrchestrator(InventoryService inventory, PricingService pricing,
                                         RatingsService ratings, AmenitiesService amenities,
                                         CancellationService cancellation) {
        return new SearchOrchestrator(inventory, pricing, ratings, amenities, cancellation);
    }
}
