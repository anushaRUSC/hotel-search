package com.example.hotelsearch.api;

public sealed interface SearchResponse permits HotelSearchResponse, ContractBSearchResponse, ContractCSearchResponse {
    SearchStatus status();
}
