package scheduler.engine;

import static scheduler.engine.EngineTestSupport.run;

import java.util.ArrayList;
import java.util.List;

import scheduler.model.AlgorithmType;
import scheduler.model.EventType;
import scheduler.model.ExecutionSlice;
import scheduler.model.ReadyQueueSnapshot;
import scheduler.model.Scenario;
import scheduler.model.SimulationEvent;
import scheduler.model.SimulationResult;
import scheduler.model.SliceKind;
import scheduler.testing.Check;
import scheduler.testing.TestSuite;

/** Property tests (DEL-05 B6): TC-ENG-17 and TC-MET-02 on 1 000 seeded scenarios per algorithm. */
public final class PropertyTest implements TestSuite {

    static final int SCENARIOS = 1000;

    @Override
    public String name() {
        return "PropertyTest";
    }

    @Override
    public List<Test> tests() {
        return List.of(
                new Test("UNIT independent checker: no violation on the F-01 results; a gap is caught",
                        PropertyTest::checkerSanity),
                new Test("TC-ENG-17 1000 seeded scenarios per algorithm: no invariant violation and no exception",
                        PropertyTest::invariants),
                new Test("UNIT consistency check: valid fixture results pass; reordered or misplaced items are caught",
                        PropertyTest::consistencySanity),
                new Test("UNIT 1000 seeded scenarios per algorithm: snapshots, event times and section 6.2 order",
                        PropertyTest::consistency),
                new Test("TC-MET-02 1000 seeded scenarios: equal Cmax, idle slices, utilisation and throughput",
                        PropertyTest::workConserving));
    }

    private static void checkerSanity() {
        for (AlgorithmType type : AlgorithmType.values()) {
            Check.equal(List.of(), IndependentInvariantChecker.violations(run(Fixtures.f01(2), type)), "F-01 " + type);
        }
        SimulationResult r = run(Fixtures.f01(2), AlgorithmType.FCFS);
        SimulationResult broken = new SimulationResult(r.scenario(), r.algorithm(), List.of(
                ExecutionSlice.process("P1", 0, 6), ExecutionSlice.process("P2", 7, 10),
                ExecutionSlice.process("P3", 10, 11)), r.events(), r.queueSnapshots(), r.processMetrics(), r.summary());
        Check.isTrue(IndependentInvariantChecker.violations(broken).stream().anyMatch(v -> v.startsWith("I1")),
                "the gap is reported as I1");
    }

    private static void invariants() {
        List<Scenario> scenarios = WorkloadGenerator.generate(SCENARIOS);
        for (Scenario scenario : scenarios) {
            for (AlgorithmType type : AlgorithmType.values()) {
                SimulationResult r;
                try {
                    r = run(scenario, type);
                } catch (RuntimeException e) {
                    throw new AssertionError("the engine threw " + e + "\n"
                            + WorkloadGenerator.describe(scenario, type), e);
                }
                List<String> violations = IndependentInvariantChecker.violations(r);
                if (!violations.isEmpty()) {
                    throw new AssertionError(violations + "\n" + WorkloadGenerator.describe(scenario, type));
                }
            }
        }
        System.out.println("      [TC-ENG-17] seed " + WorkloadGenerator.SEED + ": " + scenarios.size()
                + " scenarios x 3 algorithms checked by the independent checker");
    }

    private static void consistencySanity() {
        List<Scenario> fixtures = List.of(Fixtures.f01(2), Fixtures.f02(), Fixtures.f03(), Fixtures.f04());
        for (Scenario scenario : fixtures) {
            for (AlgorithmType type : AlgorithmType.values()) {
                Check.equal(List.of(), IndependentInvariantChecker.consistency(run(scenario, type)),
                        scenario.name() + " " + type);
            }
        }
        // Each broken copy keeps I1–I10 intact, so only the named consistency branch can report it.
        SimulationResult rr = run(Fixtures.f01(2), AlgorithmType.RR);
        expectCaught(withSnapshot(rr, 2, List.of("P3")), "consistency: snapshot at 2 is [P3]");
        expectCaught(withSnapshot(rr, 2, List.of("P3", "P1", "P1")), "consistency: snapshot at 2 is [P3, P1, P1]");
        expectCaught(withSnapshot(run(Fixtures.f03(), AlgorithmType.FCFS), 0, List.of("C", "B")),
                "consistency: snapshot at 0 is out of order: [C, B]");
        expectCaught(withSnapshot(run(Fixtures.f03(), AlgorithmType.SJF), 0, List.of("B", "A")),
                "consistency: snapshot at 0 is out of order: [B, A]");
        expectCaught(withEvent(rr, EventType.ARRIVAL, 1, 0, "P2"), "consistency: ARRIVAL of P2 at 0");
        SimulationResult fcfs = run(Fixtures.f01(2), AlgorithmType.FCFS);
        expectCaught(withEvent(fcfs, EventType.COMPLETION, 10, 9, "P3"), "consistency: COMPLETION of P3 at 9");
        expectCaught(withEvent(fcfs, EventType.DISPATCH, 6, 6, "P3"),
                "consistency: DISPATCH 1 does not start process slice 1");
        expectCaught(withEvent(run(Fixtures.f02(), AlgorithmType.FCFS), EventType.CPU_IDLE, 5, 6, null),
                "consistency: CPU_IDLE events do not match the idle slices");
        List<SimulationEvent> withoutEnd = fcfs.events().subList(0, fcfs.events().size() - 1);
        expectCaught(withEvents(fcfs, withoutEnd), "consistency: SIMULATION_END must occur once, last, at Cmax");
        List<SimulationEvent> shifted = new ArrayList<>();
        for (SimulationEvent e : fcfs.events()) {
            shifted.add(new SimulationEvent(e.sequence() + 1, e.time(), e.type(), e.processId(), e.message()));
        }
        expectCaught(withEvents(fcfs, shifted), "consistency: event 0 has sequence 1");
        SimulationResult f08 = run(Fixtures.f08(), AlgorithmType.FCFS);
        List<SimulationEvent> swapped = new ArrayList<>();
        int[] order = {0, 1, 3, 2, 4, 5, 6}; // ARRIVAL P2 moved before COMPLETION P1 at t=2
        for (int k = 0; k < order.length; k++) {
            SimulationEvent e = f08.events().get(order[k]);
            swapped.add(new SimulationEvent(k, e.time(), e.type(), e.processId(), e.message()));
        }
        expectCaught(withEvents(f08, swapped), "consistency: COMPLETION after ARRIVAL at 2");
        SimulationResult f02 = run(Fixtures.f02(), AlgorithmType.FCFS);
        SimulationResult idleArrival = new SimulationResult(f02.scenario(), f02.algorithm(),
                List.of(ExecutionSlice.idle(0, 3), ExecutionSlice.process("P1", 3, 6), ExecutionSlice.idle(6, 8),
                        ExecutionSlice.process("P2", 8, 10)), f02.events(), f02.queueSnapshots(),
                f02.processMetrics(), f02.summary());
        Check.equal(List.of("consistency: P1 arrives inside the idle slice at 0"),
                IndependentInvariantChecker.arrivalsInsideIdle(idleArrival), "an arrival inside an idle slice");
    }

    /** The same result with the {@code type} event at {@code at} moved to {@code time} and given {@code newId}. */
    private static SimulationResult withEvent(SimulationResult r, EventType type, int at, int time, String newId) {
        List<SimulationEvent> events = new ArrayList<>(r.events());
        for (int i = 0; i < events.size(); i++) {
            SimulationEvent e = events.get(i);
            if (e.type() == type && e.time() == at) {
                events.set(i, new SimulationEvent(e.sequence(), time, type, newId, e.message()));
            }
        }
        return withEvents(r, events);
    }

    private static SimulationResult withEvents(SimulationResult r, List<SimulationEvent> events) {
        return new SimulationResult(r.scenario(), r.algorithm(), r.slices(), events, r.queueSnapshots(),
                r.processMetrics(), r.summary());
    }

    /** The same result with the snapshot at {@code time} replaced. */
    private static SimulationResult withSnapshot(SimulationResult r, int time, List<String> queue) {
        List<ReadyQueueSnapshot> snapshots = new ArrayList<>();
        for (ReadyQueueSnapshot s : r.queueSnapshots()) {
            snapshots.add(s.time() == time ? new ReadyQueueSnapshot(time, queue) : s);
        }
        return new SimulationResult(r.scenario(), r.algorithm(), r.slices(), r.events(), snapshots,
                r.processMetrics(), r.summary());
    }

    /** The consistency check must report a finding that starts with {@code expected}, and no I1–I10 violation. */
    private static void expectCaught(SimulationResult broken, String expected) {
        List<String> found = IndependentInvariantChecker.consistency(broken);
        Check.isTrue(found.stream().anyMatch(f -> f.startsWith(expected)), "\"" + expected + "\" expected; found "
                + found);
    }

    private static void consistency() {
        List<Scenario> scenarios = WorkloadGenerator.generate(SCENARIOS);
        for (Scenario scenario : scenarios) {
            for (AlgorithmType type : AlgorithmType.values()) {
                List<String> found = IndependentInvariantChecker.consistency(run(scenario, type));
                if (!found.isEmpty()) {
                    throw new AssertionError(found + "\n" + WorkloadGenerator.describe(scenario, type));
                }
            }
        }
        System.out.println("      [consistency] seed " + WorkloadGenerator.SEED + ": " + scenarios.size()
                + " scenarios x 3 algorithms checked for snapshots, event times and same-instant order");
    }

    private static void workConserving() {
        for (Scenario scenario : WorkloadGenerator.generate(SCENARIOS)) {
            SimulationResult fcfs = run(scenario, AlgorithmType.FCFS);
            for (AlgorithmType type : List.of(AlgorithmType.SJF, AlgorithmType.RR)) {
                SimulationResult other = run(scenario, type);
                boolean equal = fcfs.makespan() == other.makespan()
                        && idleSlices(fcfs).equals(idleSlices(other))
                        && fcfs.summary().cpuUtilizationPercent() == other.summary().cpuUtilizationPercent()
                        && fcfs.summary().throughput() == other.summary().throughput();
                if (!equal) {
                    throw new AssertionError("FCFS and " + type + " differ in Cmax, idle time or rates\n"
                            + WorkloadGenerator.describe(scenario, type));
                }
            }
        }
    }

    private static List<ExecutionSlice> idleSlices(SimulationResult r) {
        return r.slices().stream().filter(s -> s.kind() == SliceKind.IDLE).toList();
    }
}
