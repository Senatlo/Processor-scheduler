package scheduler.engine;

import java.util.ArrayList;
import java.util.List;

import scheduler.model.AlgorithmType;
import scheduler.model.EventType;
import scheduler.model.ExecutionSlice;
import scheduler.model.ProcessMetrics;
import scheduler.model.ReadyQueueSnapshot;
import scheduler.model.Scenario;
import scheduler.model.SimulationEvent;
import scheduler.model.SimulationResult;
import scheduler.model.SliceKind;
import scheduler.testing.Check;

/** Shared helpers that turn results into the QA-02 notation, so expected values stay typed literals. */
final class EngineTestSupport {

    static final SchedulerEngine ENGINE = new SchedulerEngine();

    private EngineTestSupport() {
    }

    static SimulationResult run(Scenario scenario, AlgorithmType type) {
        return ENGINE.simulate(scenario, type);
    }

    /** QA-02 §2 trace notation, for example {@code IDLE[0,2) P1[2,5)}. */
    static String trace(List<ExecutionSlice> slices) {
        List<String> parts = new ArrayList<>();
        for (ExecutionSlice s : slices) {
            String label = s.kind() == SliceKind.IDLE ? "IDLE" : s.processId();
            parts.add(label + "[" + s.start() + "," + s.end() + ")");
        }
        return String.join(" ", parts);
    }

    /** One row per process in input order: "id A B S C T W R". */
    static List<String> metricRows(SimulationResult r) {
        List<String> rows = new ArrayList<>();
        for (ProcessMetrics m : r.processMetrics()) {
            rows.add(m.processId() + " " + m.arrivalTime() + " " + m.burstTime() + " " + m.firstStartTime() + " "
                    + m.completionTime() + " " + m.turnaroundTime() + " " + m.waitingTime() + " " + m.responseTime());
        }
        return rows;
    }

    /** "sequence|time|TYPE|id|message", with "-" for no process. */
    static List<String> eventRows(SimulationResult r) {
        List<String> rows = new ArrayList<>();
        for (SimulationEvent e : r.events()) {
            String id = e.processId() == null ? "-" : e.processId();
            rows.add(e.sequence() + "|" + e.time() + "|" + e.type() + "|" + id + "|" + e.message());
        }
        return rows;
    }

    /** "time|DISPATCH|id|message" for every DISPATCH event, in order. */
    static List<String> dispatchRows(SimulationResult r) {
        List<String> rows = new ArrayList<>();
        for (SimulationEvent e : r.events()) {
            if (e.type() == EventType.DISPATCH) {
                rows.add(e.time() + "|" + e.type() + "|" + e.processId() + "|" + e.message());
            }
        }
        return rows;
    }

    /** "t:[queue]" for every snapshot, for example {@code 0:[] 1:[P2] 2:[P2, P3]}. */
    static String snapshots(SimulationResult r) {
        List<String> parts = new ArrayList<>();
        for (ReadyQueueSnapshot s : r.queueSnapshots()) {
            parts.add(s.time() + ":" + s.processIds());
        }
        return String.join(" ", parts);
    }

    static void expect(SimulationResult r, String what, String expectedTrace, String... expectedRows) {
        Check.equal(expectedTrace, trace(r.slices()), what + " trace");
        Check.equal(List.of(expectedRows), metricRows(r), what + " metrics (id A B S C T W R)");
    }

    static void totals(SimulationResult r, String what, long turnaround, long waiting, long response) {
        Check.equal(turnaround, r.summary().totalTurnaround(), what + " total turnaround");
        Check.equal(waiting, r.summary().totalWaiting(), what + " total waiting");
        Check.equal(response, r.summary().totalResponse(), what + " total response");
    }
}
