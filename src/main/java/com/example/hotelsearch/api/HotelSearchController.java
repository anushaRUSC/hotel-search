package com.example.hotelsearch.api;

import com.example.hotelsearch.model.SearchCriteria;
import com.example.hotelsearch.search.SearchOrchestrator;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
public class HotelSearchController {
    private final SearchOrchestrator orchestrator;

    public HotelSearchController(SearchOrchestrator orchestrator) {
        this.orchestrator = orchestrator;
    }

    @PostMapping(path = "/hotels/search", consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    public HotelSearchResponse search(@RequestBody HotelSearchRequest request) {
        SearchCriteria criteria;
        try {
            criteria = SearchRequestParser.parse(request);
        } catch (IllegalArgumentException error) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, error.getMessage(), error);
        }
        return HotelSearchResponseBuilder.success(orchestrator.search(criteria));
    }
}
