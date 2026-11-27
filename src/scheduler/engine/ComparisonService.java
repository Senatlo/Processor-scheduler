package scheduler.engine;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.ToLongFunction;

import scheduler.model.AlgorithmType;
import scheduler.model.ComparisonResult;
import scheduler.model.Scenario;
import scheduler.model.SimulationResult;
import scheduler.model.SummaryMetrics;

/**
 * Runs FCFS, SJF and RR on one scenario instance, so every algorithm sees identical input (FR-CMP-01), and finds the
 * best averages by exact integer totals (FR-CMP-05; DES-03 §5.2).
 */
public final class ComparisonService {

    private final SchedulerEngine engine;

    public ComparisonService(SchedulerEngine engine) {
        this.engine = Objects.requireNonNull(engine, "engine");
    }

    /** Simulates the same {@code scenario} object with all three algorithms; throws as {@code simulate} does. */
    public ComparisonResult compare(Scenario scenario) {
        Objects.requireNonNull(scenario, "scenario");
        Map<AlgorithmType, SimulationResult> results = new EnumMap<>(AlgorithmType.class);
        for (AlgorithmType type : AlgorithmType.values()) {
            results.put(type, engine.simulate(scenario, type));
        }
        return new ComparisonResult(scenario, results);
    }

    /** Every algorithm with the lowest total waiting time, in FCFS, SJF, RR order. */
    public static List<AlgorithmType> lowestAverageWaiting(ComparisonResult comparison) {
        return lowest(comparison, SummaryMetrics::totalWaiting);
    }

    /** Every algorithm with the lowest total turnaround time, in FCFS, SJF, RR order. */
    public static List<AlgorithmType> lowestAverageTurnaround(ComparisonResult comparison) {
        return lowest(comparison, SummaryMetrics::totalTurnaround);
    }

    // All results share n, so comparing exact totals is the same as comparing averages, without rounding.
    private static List<AlgorithmType> lowest(ComparisonResult comparison, ToLongFunction<SummaryMetrics> total) {
        long best = Long.MAX_VALUE;
        for (SimulationResult r : comparison.results().values()) {
            best = Math.min(best, total.applyAsLong(r.summary()));
        }
        List<AlgorithmType> winners = new ArrayList<>();
        for (Map.Entry<AlgorithmType, SimulationResult> entry : comparison.results().entrySet()) {
            if (total.applyAsLong(entry.getValue().summary()) == best) {
                winners.add(entry.getKey());
            }
        }
        return List.copyOf(winners);
    }
}
