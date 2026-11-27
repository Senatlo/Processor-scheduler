package scheduler.engine;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import scheduler.engine.ScenarioValidator.Code;
import scheduler.model.AlgorithmType;
import scheduler.model.EventType;
import scheduler.model.ExecutionSlice;
import scheduler.model.Limits;
import scheduler.model.ProcessMetrics;
import scheduler.model.ProcessSpec;
import scheduler.model.Scenario;
import scheduler.model.SimulationResult;
import scheduler.model.SliceKind;
import scheduler.model.SummaryMetrics;
import scheduler.model.ValidationError;

/**
 * Runs one algorithm on one scenario and returns a checked, immutable result (DES-02 §3.3). Steps: the two checks of
 * DES-03 §8.4, scheduling, metrics, then the invariant check. Deterministic (FR-ENG-10) and safe to call from any
 * thread.
 */
public final class SchedulerEngine {

    private final Map<AlgorithmType, SchedulingAlgorithm> algorithms;

    /** An engine with the three schedulers of DES-03 §4: FCFS, non-preemptive SJF and Round Robin. */
    public SchedulerEngine() {
        this(Map.of(AlgorithmType.FCFS, new FCFSScheduler(), AlgorithmType.SJF, new SJFScheduler(),
                AlgorithmType.RR, new RoundRobinScheduler()));
    }

    /** Test seam (CR-04): runs the given algorithms instead of the three schedulers. */
    SchedulerEngine(Map<AlgorithmType, SchedulingAlgorithm> algorithms) {
        this.algorithms = Collections.unmodifiableMap(new EnumMap<>(algorithms));
    }

    /**
     * Simulates {@code scenario} with {@code type}. The result refers to the same scenario instance.
     *
     * @throws InvalidScenarioException for an empty scenario (FR-VAL-08) or one over the slice limit (FR-VAL-09)
     * @throws TraceInvariantException  if the trace breaks an invariant, which means an engine defect
     */
    public SimulationResult simulate(Scenario scenario, AlgorithmType type) {
        Objects.requireNonNull(scenario, "scenario");
        Objects.requireNonNull(type, "type");
        if (scenario.processes().isEmpty()) {
            throw new InvalidScenarioException(List.of(new ValidationError(ValidationError.FIELD_PROCESSES, 0,
                    ScenarioValidator.messageFor(Code.V_EMPTY_RUN))));
        }
        long slices = processSliceCount(scenario, type);
        if (slices > Limits.MAX_PROCESS_SLICES) {
            throw new InvalidScenarioException(List.of(new ValidationError(ValidationError.FIELD_QUANTUM, 0,
                    ScenarioValidator.messageFor(Code.V_SLICES, scenario.quantum(), slices))));
        }
        SchedulingAlgorithm algorithm = algorithms.get(type);
        if (algorithm == null) {
            throw new IllegalStateException("No scheduler for " + type);
        }
        ScheduleTrace trace = algorithm.schedule(scenario);
        requireEveryProcessRuns(scenario, trace);
        List<ProcessMetrics> metrics = MetricsCalculator.perProcess(scenario, trace.slices());
        int dispatches = (int) trace.events().stream().filter(e -> e.type() == EventType.DISPATCH).count();
        SummaryMetrics summary = MetricsCalculator.summary(metrics, dispatches);
        SimulationResult result = new SimulationResult(scenario, type, trace.slices(), trace.events(),
                trace.queueSnapshots(), metrics, summary);
        List<String> violations = TraceInvariantChecker.check(result);
        if (!violations.isEmpty()) {
            throw new TraceInvariantException(violations);
        }
        return result;
    }

    /**
     * DES-02 §3.3: a process without a PROCESS slice is an engine defect (I2), reported before metrics are built.
     * Deliberately narrow: it only guards {@link MetricsCalculator}; the full I1–I10 check runs afterwards.
     */
    private static void requireEveryProcessRuns(Scenario scenario, ScheduleTrace trace) {
        Set<String> ran = new HashSet<>();
        for (ExecutionSlice s : trace.slices()) {
            if (s.kind() == SliceKind.PROCESS) {
                ran.add(s.processId());
            }
        }
        List<String> missing = new ArrayList<>();
        for (ProcessSpec p : scenario.processes()) {
            if (!ran.contains(p.id())) {
                missing.add("I2 " + p.id() + " has no PROCESS slice");
            }
        }
        if (!missing.isEmpty()) {
            throw new TraceInvariantException(missing);
        }
    }

    /** DES-03 §8.3: n PROCESS slices for FCFS and SJF; the sum of ceil(B/q) for RR, computed in long. */
    public static long processSliceCount(Scenario scenario, AlgorithmType type) {
        Objects.requireNonNull(scenario, "scenario");
        if (type != AlgorithmType.RR) {
            return scenario.processes().size();
        }
        long quantum = scenario.quantum();
        long total = 0;
        for (ProcessSpec p : scenario.processes()) {
            total += (p.burstTime() + quantum - 1) / quantum;
        }
        return total;
    }
}
