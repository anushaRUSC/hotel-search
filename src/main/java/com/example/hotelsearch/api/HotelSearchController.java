package com.example.hotelsearch.api;

import com.example.hotelsearch.fault.ExperimentContext;
import com.example.hotelsearch.fault.ExperimentContextResolver;
import com.example.hotelsearch.model.SearchCriteria;
import com.example.hotelsearch.search.SearchExecutionResult;
import com.example.hotelsearch.search.SearchOrchestrator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

@RestController
public class HotelSearchController {
    private static final Logger LOGGER = LoggerFactory.getLogger(HotelSearchController.class);

    private final SearchOrchestrator orchestrator;
    private final ExperimentContextResolver contextResolver;

    public HotelSearchController(SearchOrchestrator orchestrator, ExperimentContextResolver contextResolver) {
        this.orchestrator = orchestrator;
        this.contextResolver = contextResolver;
    }

    @PostMapping(path = "/hotels/search", consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    public SearchResponse search(@RequestBody HotelSearchRequest request,
                                 @RequestHeader(name = "X-Experiment-Scenario", required = false) String scenarioId,
                                 @RequestHeader(name = "X-Experiment-Attempt", required = false) String attempt,
                                 @RequestHeader HttpHeaders headers) {
        SearchCriteria criteria;
        try {
            criteria = SearchRequestParser.parse(request);
        } catch (IllegalArgumentException error) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, error.getMessage(), error);
        }
        ExperimentContext context = resolveContext(scenarioId, attempt);
        ApiContract contract = resolveContract(headers.get("X-Experiment-Contract"));
        SearchExecutionResult execution = orchestrator.executeSearch(criteria, context);
        SearchResponse response = HotelSearchResponseBuilder.build(execution, contract);
        logExecution(context, execution, response.status());
        return response;
    }

    private ExperimentContext resolveContext(String scenarioId, String attempt) {
        if (scenarioId == null && attempt == null) {
            return contextResolver.resolve(null, null);
        }
        try {
            return contextResolver.resolve(scenarioId, attempt);
        } catch (IllegalArgumentException error) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Supply both experiment headers with a configured scenario ID and an attempt of 1 or 2", error);
        }
    }

    private static ApiContract resolveContract(List<String> values) {
        if (values == null) {
            return ApiContract.A;
        }
        if (values.size() == 1) {
            String value = values.getFirst();
            for (ApiContract contract : ApiContract.values()) {
                if (contract.name().equals(value)) {
                    return contract;
                }
            }
        }
        throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Supply one X-Experiment-Contract value of A, B, or C");
    }

    private static void logExecution(ExperimentContext context, SearchExecutionResult execution, SearchStatus status) {
        if (LOGGER.isInfoEnabled()) {
            List<String> dependencies = execution.dependencyOutcomes().results().stream()
                    .map(result -> "%s=%s affectedHotelIds=%s".formatted(result.service(), result.status(),
                            result.unavailableHotelIds().stream().sorted().toList()))
                    .toList();
            LOGGER.info("Hotel search scenarioId={} attempt={} status={} dependencies={}",
                    context.scenarioId(), context.attempt(), status, dependencies);
        }
    }
}
