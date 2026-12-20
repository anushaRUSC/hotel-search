package com.example.hotelsearch.fault;

import com.fasterxml.jackson.core.StreamReadFeature;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectReader;
import com.fasterxml.jackson.databind.cfg.CoercionAction;
import com.fasterxml.jackson.databind.cfg.CoercionInputShape;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.databind.type.LogicalType;
import org.springframework.core.io.Resource;

import java.io.IOException;
import java.io.InputStream;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;

public final class FaultScenarioRepository {
    private static final List<String> ATTEMPTS = List.of("1", "2");
    private static final ObjectReader READER = JsonMapper.builder()
            .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
            .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, DeserializationFeature.FAIL_ON_NUMBERS_FOR_ENUMS,
                    DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .withCoercionConfig(LogicalType.Textual, config -> config
                    .setCoercion(CoercionInputShape.Integer, CoercionAction.Fail)
                    .setCoercion(CoercionInputShape.Float, CoercionAction.Fail)
                    .setCoercion(CoercionInputShape.Boolean, CoercionAction.Fail))
            .build()
            .readerFor(FaultScenarioConfiguration.class);

    private final Map<String, FaultScenario> scenarios;

    public FaultScenarioRepository(Resource resource, Predicate<String> hotelIdExists) {
        try (InputStream input = resource.getInputStream()) {
            FaultScenarioConfiguration configuration = READER.readValue(input);
            scenarios = indexScenarios(configuration, hotelIdExists);
        } catch (IOException | IllegalArgumentException error) {
            throw new IllegalStateException("Cannot load fault scenarios from " + resource.getDescription()
                    + ": " + error.getMessage(), error);
        }
    }

    public Optional<FaultScenario> findById(String id) {
        return Optional.ofNullable(scenarios.get(id));
    }

    FaultScenario requireById(String id) {
        return findById(id).orElseThrow(() -> new IllegalArgumentException("unknown experiment scenario ID '" + id + "'"));
    }

    private static Map<String, FaultScenario> indexScenarios(FaultScenarioConfiguration configuration,
                                                             Predicate<String> hotelIdExists) {
        if (configuration == null || configuration.scenarios() == null) {
            throw invalid("scenarios", "must be an array");
        }
        Map<String, FaultScenario> byId = new HashMap<>();
        for (int i = 0; i < configuration.scenarios().size(); i++) {
            FaultScenario scenario = configuration.scenarios().get(i);
            String path = "scenarios[" + i + "]";
            if (scenario == null) {
                throw invalid(path, "must be an object");
            }
            if (scenario.id() == null || scenario.id().isBlank()) {
                throw invalid(path + ".id", "must be a nonblank string");
            }
            String location = "scenario '" + scenario.id() + "'";
            if (byId.putIfAbsent(scenario.id(), scenario) != null) {
                throw invalid(path + ".id", "duplicate scenario ID '" + scenario.id() + "'");
            }
            if (scenario.description() == null || scenario.description().isBlank()) {
                throw invalid(location + ".description", "must be a nonblank string");
            }
            validateAttempts(scenario.attempts(), location, hotelIdExists);
        }
        return Map.copyOf(byId);
    }

    private static void validateAttempts(Map<String, List<FailureDefinition>> attempts, String scenario,
                                         Predicate<String> hotelIdExists) {
        if (attempts == null) {
            throw invalid(scenario + ".attempts", "must define attempts 1 and 2");
        }
        for (String attempt : attempts.keySet()) {
            if (!ATTEMPTS.contains(attempt)) {
                throw invalid(scenario + ".attempts", "unsupported attempt '" + attempt + "'. Expected 1 or 2.");
            }
        }
        for (String attempt : ATTEMPTS) {
            String path = scenario + ".attempts[" + attempt + "]";
            if (!attempts.containsKey(attempt)) {
                throw invalid(path, "attempt is required");
            }
            List<FailureDefinition> failures = attempts.get(attempt);
            if (failures == null) {
                throw invalid(path, "must be an array");
            }
            EnumSet<DependencyService> services = EnumSet.noneOf(DependencyService.class);
            for (int i = 0; i < failures.size(); i++) {
                String failurePath = path + "[" + i + "]";
                FailureDefinition failure = failures.get(i);
                if (failure == null) {
                    throw invalid(failurePath, "failure definition must be an object");
                }
                if (failure.service() == null) {
                    throw invalid(failurePath + ".service", "service is required");
                }
                if (!services.add(failure.service())) {
                    throw invalid(failurePath + ".service", "duplicate dependency service " + failure.service());
                }
                validateHotelScope(failure, failurePath, hotelIdExists);
            }
        }
    }

    private static void validateHotelScope(FailureDefinition failure, String path, Predicate<String> hotelIdExists) {
        if (failure.hotelScope() == null) {
            throw invalid(path + ".hotelScope", "hotelScope is required");
        }
        List<String> ids = failure.hotelIds();
        if (failure.hotelScope() == HotelScope.ALL_HOTELS) {
            if (ids != null) {
                throw invalid(path + ".hotelIds", "must be omitted for ALL_HOTELS");
            }
            return;
        }
        if (ids == null || ids.isEmpty()) {
            throw invalid(path + ".hotelIds", "must be a nonempty array for SELECTED_HOTELS");
        }
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < ids.size(); i++) {
            String id = ids.get(i);
            String idPath = path + ".hotelIds[" + i + "]";
            if (id.isBlank()) {
                throw invalid(idPath, "hotel ID must be nonblank");
            }
            if (!seen.add(id)) {
                throw invalid(idPath, "duplicate hotel ID '" + id + "'");
            }
            if (!hotelIdExists.test(id)) {
                throw invalid(idPath, "unknown hotel ID '" + id + "'");
            }
        }
    }

    private static IllegalArgumentException invalid(String path, String message) {
        return new IllegalArgumentException(path + ": " + message);
    }
}
