package scheduler.engine;

import static scheduler.engine.EngineTestSupport.run;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import scheduler.model.AlgorithmType;
import scheduler.model.EventType;
import scheduler.model.ExecutionSlice;
import scheduler.model.ProcessMetrics;
import scheduler.model.ReadyQueueSnapshot;
import scheduler.model.Scenario;
import scheduler.model.SimulationEvent;
import scheduler.model.SimulationResult;
import scheduler.model.SummaryMetrics;
import scheduler.testing.Check;
import scheduler.testing.TestSuite;

/**
 * QA-02 §5.7 and DEL-05 B3: one hand-built broken result per invariant I1–I10, each a copy of a valid F-01 or F-02
 * result with a single deliberate fault, must be reported with that invariant's ID.
 */
public final class TraceInvariantCheckerTest implements TestSuite {

    @Override
    public String name() {
        return "TraceInvariantCheckerTest";
    }

    @Override
    public List<Test> tests() {
        return List.of(
                new Test("UNIT invariants: valid F-01 and F-02 results have no violation",
                        TraceInvariantCheckerTest::valid),
                new Test("UNIT invariants: I1 a gap between slices is reported", TraceInvariantCheckerTest::i1),
                new Test("UNIT invariants: I2 a process running less than its burst is reported",
                        TraceInvariantCheckerTest::i2),
                new Test("UNIT invariants: I3 a process running before its arrival is reported",
                        TraceInvariantCheckerTest::i3),
                new Test("UNIT invariants: I4 two adjacent idle slices are reported", TraceInvariantCheckerTest::i4),
                new Test("UNIT invariants: I5 metrics that do not follow from the slices are reported",
                        TraceInvariantCheckerTest::i5),
                new Test("UNIT invariants: I6 a busy time that differs from the bursts is reported",
                        TraceInvariantCheckerTest::i6),
                new Test("UNIT invariants: I7 events out of time order are reported", TraceInvariantCheckerTest::i7),
                new Test("UNIT invariants: I8 an RR slice longer than q is reported", TraceInvariantCheckerTest::i8),
                new Test("UNIT invariants: I9 an FCFS process with two slices is reported",
                        TraceInvariantCheckerTest::i9),
                new Test("UNIT invariants: I10 a snapshot holding the running process is reported",
                        TraceInvariantCheckerTest::i10),
                new Test("UNIT invariants: the engine throws TraceInvariantException for a broken trace",
                        TraceInvariantCheckerTest::engineRejectsBrokenTrace),
                new Test("UNIT invariants: I2 a process running longer than its burst is reported",
                        TraceInvariantCheckerTest::i2OverRun),
                new Test("UNIT invariants: I4 a process ready while the CPU idles is reported",
                        TraceInvariantCheckerTest::i4ReadyWhileIdle),
                new Test("UNIT invariants: I4 an idle slice that does not end at an arrival is reported",
                        TraceInvariantCheckerTest::i4NotEndingAtArrival),
                new Test("UNIT invariants: I7 a missing ARRIVAL is reported",
                        TraceInvariantCheckerTest::i7MissingArrival),
                new Test("UNIT invariants: I7 DISPATCH events that do not match the process slices are reported",
                        TraceInvariantCheckerTest::i7DispatchMismatch),
                new Test("UNIT invariants: I8 a short RR slice that does not end in completion is reported",
                        TraceInvariantCheckerTest::i8ShortSlice),
                new Test("UNIT invariants: the engine reports a scheduler that leaves out a process as I2",
                        TraceInvariantCheckerTest::engineRejectsMissingProcess));
    }

    private static void i2OverRun() {
        expectMessage(withSlices(fcfs(), List.of(ExecutionSlice.process("P1", 0, 7), ExecutionSlice.process("P2", 7, 9),
                ExecutionSlice.process("P3", 9, 10))), "I2 P1 runs 7 units, burst 6");
    }

    private static void i4ReadyWhileIdle() {
        SimulationResult r = run(Fixtures.f02(), AlgorithmType.FCFS);
        expectMessage(withSlices(r, List.of(ExecutionSlice.idle(0, 2), ExecutionSlice.process("P1", 2, 4),
                ExecutionSlice.idle(4, 5), ExecutionSlice.process("P1", 5, 6), ExecutionSlice.idle(6, 8),
                ExecutionSlice.process("P2", 8, 10))), "I4 P1 is unfinished while the CPU idles at 4");
    }

    private static void i4NotEndingAtArrival() {
        SimulationResult r = run(Fixtures.f02(), AlgorithmType.FCFS);
        expectMessage(withSlices(r, List.of(ExecutionSlice.idle(0, 3), ExecutionSlice.process("P1", 3, 6),
                ExecutionSlice.idle(6, 8), ExecutionSlice.process("P2", 8, 10))),
                "I4 idle slice [0,3) does not end at an arrival");
    }

    private static void i7MissingArrival() {
        SimulationResult r = fcfs();
        List<SimulationEvent> events = r.events().stream()
                .filter(e -> !(e.type() == EventType.ARRIVAL && "P2".equals(e.processId()))).toList();
        expectMessage(new SimulationResult(r.scenario(), r.algorithm(), r.slices(), events, r.queueSnapshots(),
                r.processMetrics(), r.summary()), "I7 P2 needs exactly one ARRIVAL and one COMPLETION");
    }

    private static void i7DispatchMismatch() {
        SimulationResult r = fcfs();
        List<SimulationEvent> events = r.events().stream()
                .filter(e -> !(e.type() == EventType.DISPATCH && "P3".equals(e.processId()))).toList();
        expectMessage(new SimulationResult(r.scenario(), r.algorithm(), r.slices(), events, r.queueSnapshots(),
                r.processMetrics(), r.summary()), "I7 2 DISPATCH events, 3 process slices, summary 3");
    }

    private static void i8ShortSlice() {
        SimulationResult r = run(Fixtures.f01(2), AlgorithmType.RR);
        expectMessage(withSlices(r, List.of(ExecutionSlice.process("P1", 0, 1), ExecutionSlice.process("P2", 1, 3),
                ExecutionSlice.process("P3", 3, 4), ExecutionSlice.process("P1", 4, 6),
                ExecutionSlice.process("P2", 6, 7), ExecutionSlice.process("P1", 7, 9),
                ExecutionSlice.process("P1", 9, 10))), "I8 short slice of P1 at 0 does not end in completion");
    }

    private static void engineRejectsMissingProcess() {
        SimulationResult valid = fcfs();
        SchedulingAlgorithm dropsP3 = new SchedulingAlgorithm() {
            @Override
            public AlgorithmType type() {
                return AlgorithmType.FCFS;
            }

            @Override
            public ScheduleTrace schedule(Scenario scenario) {
                List<ExecutionSlice> slices = List.of(ExecutionSlice.process("P1", 0, 6),
                        ExecutionSlice.process("P2", 6, 9));
                return new ScheduleTrace(slices, valid.events(), valid.queueSnapshots());
            }
        };
        SchedulerEngine engine = new SchedulerEngine(Map.of(AlgorithmType.FCFS, dropsP3));
        TraceInvariantException thrown = Check.throwsType(TraceInvariantException.class,
                () -> engine.simulate(Fixtures.f01(2), AlgorithmType.FCFS), "a scheduler that leaves out P3");
        Check.equal(List.of("I2 P3 has no PROCESS slice"), thrown.violations(), "the violation names P3");
    }

    private static void expectMessage(SimulationResult broken, String message) {
        List<String> found = TraceInvariantChecker.check(broken);
        Check.isTrue(found.contains(message), "\"" + message + "\" must be reported; found " + found);
    }

    private static SimulationResult fcfs() {
        return run(Fixtures.f01(2), AlgorithmType.FCFS);
    }

    private static void valid() {
        for (AlgorithmType type : AlgorithmType.values()) {
            Check.equal(List.of(), TraceInvariantChecker.check(run(Fixtures.f01(2), type)), "F-01 " + type);
            Check.equal(List.of(), TraceInvariantChecker.check(run(Fixtures.f02(), type)), "F-02 " + type);
        }
    }

    private static void i1() {
        SimulationResult r = fcfs();
        expectReported(withSlices(r, List.of(ExecutionSlice.process("P1", 0, 6), ExecutionSlice.process("P2", 7, 10),
                ExecutionSlice.process("P3", 10, 11))), "I1");
    }

    private static void i2() {
        SimulationResult r = fcfs();
        expectReported(withSlices(r, List.of(ExecutionSlice.process("P1", 0, 6), ExecutionSlice.process("P2", 6, 8),
                ExecutionSlice.process("P3", 8, 10))), "I2");
    }

    private static void i3() {
        SimulationResult r = fcfs();
        expectReported(withSlices(r, List.of(ExecutionSlice.process("P2", 0, 3), ExecutionSlice.process("P1", 3, 9),
                ExecutionSlice.process("P3", 9, 10))), "I3");
    }

    private static void i4() {
        SimulationResult r = run(Fixtures.f02(), AlgorithmType.FCFS);
        expectReported(withSlices(r, List.of(ExecutionSlice.idle(0, 2), ExecutionSlice.process("P1", 2, 5),
                ExecutionSlice.idle(5, 6), ExecutionSlice.idle(6, 8), ExecutionSlice.process("P2", 8, 10))), "I4");
    }

    private static void i5() {
        SimulationResult r = fcfs();
        List<ProcessMetrics> metrics = new ArrayList<>(r.processMetrics());
        metrics.set(1, new ProcessMetrics("P2", 1, 3, 5, 8, 7, 4, 4)); // internally consistent, but not the slices
        expectReported(new SimulationResult(r.scenario(), r.algorithm(), r.slices(), r.events(), r.queueSnapshots(),
                metrics, r.summary()), "I5");
    }

    private static void i6() {
        SimulationResult r = fcfs();
        expectReported(new SimulationResult(r.scenario(), r.algorithm(), r.slices(), r.events(), r.queueSnapshots(),
                r.processMetrics(), SummaryMetrics.of(3, 10, 9, 3, 22, 12, 12)), "I6");
    }

    private static void i7() {
        SimulationResult r = fcfs();
        List<SimulationEvent> events = new ArrayList<>(r.events());
        SimulationEvent second = events.get(2);
        events.set(2, events.get(3));
        events.set(3, second);
        expectReported(new SimulationResult(r.scenario(), r.algorithm(), r.slices(), events, r.queueSnapshots(),
                r.processMetrics(), r.summary()), "I7");
    }

    private static void i8() {
        SimulationResult r = run(Fixtures.f01(2), AlgorithmType.RR);
        List<ExecutionSlice> slices = new ArrayList<>(r.slices());
        slices.set(0, ExecutionSlice.process("P1", 0, 3));
        slices.set(1, ExecutionSlice.process("P2", 3, 4));
        expectReported(withSlices(r, slices), "I8");
    }

    private static void i9() {
        SimulationResult r = fcfs();
        expectReported(withSlices(r, List.of(ExecutionSlice.process("P1", 0, 3), ExecutionSlice.process("P1", 3, 6),
                ExecutionSlice.process("P2", 6, 9), ExecutionSlice.process("P3", 9, 10))), "I9");
    }

    private static void i10() {
        SimulationResult r = fcfs();
        List<ReadyQueueSnapshot> snapshots = new ArrayList<>(r.queueSnapshots());
        snapshots.set(1, new ReadyQueueSnapshot(1, List.of("P2", "P1"))); // P1 is running during [0,6)
        expectReported(new SimulationResult(r.scenario(), r.algorithm(), r.slices(), r.events(), snapshots,
                r.processMetrics(), r.summary()), "I10");
    }

    private static void engineRejectsBrokenTrace() {
        SimulationResult valid = fcfs();
        SchedulingAlgorithm broken = new SchedulingAlgorithm() {
            @Override
            public AlgorithmType type() {
                return AlgorithmType.FCFS;
            }

            @Override
            public ScheduleTrace schedule(Scenario scenario) {
                List<ExecutionSlice> gap = List.of(ExecutionSlice.process("P1", 0, 6),
                        ExecutionSlice.process("P2", 7, 10), ExecutionSlice.process("P3", 10, 11));
                return new ScheduleTrace(gap, valid.events(), valid.queueSnapshots());
            }
        };
        SchedulerEngine engine = new SchedulerEngine(Map.of(AlgorithmType.FCFS, broken));
        TraceInvariantException thrown = Check.throwsType(TraceInvariantException.class,
                () -> engine.simulate(Fixtures.f01(2), AlgorithmType.FCFS), "a broken trace");
        Check.isTrue(thrown.violations().stream().anyMatch(v -> v.startsWith("I1")), "I1 is named: " + thrown);
        Check.isTrue(thrown.getMessage().startsWith("Trace invariant violated: "), "the DES-03 section 9 message");
    }

    /** The same result with other slices. A fault may also break further invariants; only the target is required. */
    private static SimulationResult withSlices(SimulationResult r, List<ExecutionSlice> slices) {
        return new SimulationResult(r.scenario(), r.algorithm(), slices, r.events(), r.queueSnapshots(),
                r.processMetrics(), r.summary());
    }

    private static void expectReported(SimulationResult broken, String invariant) {
        List<String> found = TraceInvariantChecker.check(broken);
        Check.isTrue(found.stream().anyMatch(v -> v.startsWith(invariant + " ")),
                invariant + " must be reported; found " + found);
    }
}
