package com.example.hotelsearch.fault;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

record FaultScenarioConfiguration(List<FaultScenario> scenarios) {
    FaultScenarioConfiguration {
        scenarios = scenarios == null ? null : Collections.unmodifiableList(new ArrayList<>(scenarios));
    }
}
