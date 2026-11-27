package scheduler.model;

import java.util.List;
import java.util.Objects;

/**
 * The immutable result of one simulation (DES-02 §2.2). The constructor checks structure only; the scheduling
 * invariants I1–I10 are checked by the engine before a result is returned to callers (DES-03 §9).
 */
public record SimulationResult(Scenario scenario, AlgorithmType algorithm, List<ExecutionSlice> slices,
                               List<SimulationEvent> events, List<ReadyQueueSnapshot> queueSnapshots,
                               List<ProcessMetrics> processMetrics, SummaryMetrics summary) {

    public SimulationResult {
        Objects.requireNonNull(scenario, "scenario");
        Objects.requireNonNull(algorithm, "algorithm");
        Objects.requireNonNull(summary, "summary");
        slices = List.copyOf(Objects.requireNonNull(slices, "slices"));
        events = List.copyOf(Objects.requireNonNull(events, "events"));
        queueSnapshots = List.copyOf(Objects.requireNonNull(queueSnapshots, "queueSnapshots"));
        processMetrics = List.copyOf(Objects.requireNonNull(processMetrics, "processMetrics"));
        List<ProcessSpec> processes = scenario.processes();
        if (processes.isEmpty()) {
            throw new IllegalArgumentException("A simulation result needs at least one process");
        }
        if (processMetrics.size() != processes.size() || summary.processCount() != processes.size()) {
            throw new IllegalArgumentException("Metrics must cover every process exactly once");
        }
        for (int i = 0; i < processes.size(); i++) {
            ProcessSpec spec = processes.get(i);
            ProcessMetrics row = processMetrics.get(i);
            boolean matches = row.processId().equals(spec.id()) && row.arrivalTime() == spec.arrivalTime()
                    && row.burstTime() == spec.burstTime();
            if (!matches) {
                throw new IllegalArgumentException("Metrics row " + i + " does not match process " + spec.id());
            }
        }
    }

    /** The quantum of the simulated scenario. */
    public int quantum() {
        return scenario.quantum();
    }

    /** Cmax, the completion time of the last process. */
    public int makespan() {
        return summary.makespan();
    }
}
