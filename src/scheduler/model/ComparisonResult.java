package scheduler.model;

import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;

/**
 * The results of FCFS, SJF and RR on one scenario instance (DES-02 §2.2; FR-CMP-01). The map always iterates in
 * FCFS, SJF, RR order.
 */
public record ComparisonResult(Scenario scenario, Map<AlgorithmType, SimulationResult> results) {

    public ComparisonResult {
        Objects.requireNonNull(scenario, "scenario");
        Objects.requireNonNull(results, "results");
        if (results.size() != AlgorithmType.values().length) {
            throw new IllegalArgumentException("A comparison needs exactly one result per algorithm");
        }
        for (AlgorithmType type : AlgorithmType.values()) {
            SimulationResult result = results.get(type);
            if (result == null || result.algorithm() != type) {
                throw new IllegalArgumentException("Missing or mislabelled result for " + type);
            }
            // FR-CMP-01: every algorithm receives the same scenario instance.
            if (result.scenario() != scenario) {
                throw new IllegalArgumentException("Result for " + type + " uses a different scenario instance");
            }
        }
        results = Collections.unmodifiableMap(new EnumMap<>(results));
    }
}
