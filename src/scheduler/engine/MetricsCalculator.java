package scheduler.engine;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import scheduler.model.ExecutionSlice;
import scheduler.model.ProcessMetrics;
import scheduler.model.ProcessSpec;
import scheduler.model.Scenario;
import scheduler.model.SliceKind;
import scheduler.model.SummaryMetrics;

/** The DES-03 §5 metrics, computed from the slices alone (FR-ENG-08/09). Stateless. */
public final class MetricsCalculator {

    private MetricsCalculator() {
    }

    /** Per-process metrics in input order: S = first slice start, C = last slice end, T = C−A, W = T−B, R = S−A. */
    public static List<ProcessMetrics> perProcess(Scenario scenario, List<ExecutionSlice> slices) {
        Objects.requireNonNull(scenario, "scenario");
        Map<String, Integer> firstStart = new HashMap<>();
        Map<String, Integer> lastEnd = new HashMap<>();
        for (ExecutionSlice slice : slices) {
            if (slice.kind() == SliceKind.PROCESS) {
                firstStart.putIfAbsent(slice.processId(), slice.start());
                lastEnd.put(slice.processId(), slice.end());
            }
        }
        List<ProcessMetrics> metrics = new ArrayList<>(scenario.processes().size());
        for (ProcessSpec p : scenario.processes()) {
            Integer start = firstStart.get(p.id());
            if (start == null) {
                throw new IllegalArgumentException("Process " + p.id() + " has no slice");
            }
            int completion = lastEnd.get(p.id());
            int turnaround = completion - p.arrivalTime();
            metrics.add(new ProcessMetrics(p.id(), p.arrivalTime(), p.burstTime(), start, completion, turnaround,
                    turnaround - p.burstTime(), start - p.arrivalTime()));
        }
        return List.copyOf(metrics);
    }

    /** Summary metrics over [0, Cmax] with Cmax = max C(p); totals are exact longs (DES-03 §5.2). */
    public static SummaryMetrics summary(List<ProcessMetrics> metrics, int dispatchCount) {
        if (metrics.isEmpty()) {
            throw new IllegalArgumentException("Summary metrics need at least one process");
        }
        int makespan = 0;
        int busy = 0;
        long totalTurnaround = 0;
        long totalWaiting = 0;
        long totalResponse = 0;
        for (ProcessMetrics m : metrics) {
            makespan = Math.max(makespan, m.completionTime());
            busy += m.burstTime();
            totalTurnaround += m.turnaroundTime();
            totalWaiting += m.waitingTime();
            totalResponse += m.responseTime();
        }
        return SummaryMetrics.of(metrics.size(), makespan, busy, dispatchCount, totalTurnaround, totalWaiting,
                totalResponse);
    }
}
