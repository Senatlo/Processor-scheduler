package scheduler.engine;

import static scheduler.engine.EngineTestSupport.run;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import scheduler.model.AlgorithmType;
import scheduler.model.ProcessSpec;
import scheduler.model.Scenario;
import scheduler.model.SimulationResult;
import scheduler.model.SliceKind;
import scheduler.model.ValidationError;
import scheduler.testing.Check;
import scheduler.testing.TestSuite;

/** Engine contract cases of QA-02 §5.1 (DEL-05 B3): TC-ENG-19, 21 and 22 (simulate). */
public final class SchedulerEngineTest implements TestSuite {

    private static final String EMPTY_RUN = "Add at least one process before running a simulation.";

    @Override
    public String name() {
        return "SchedulerEngineTest";
    }

    @Override
    public List<Test> tests() {
        return List.of(
                new Test("TC-ENG-19 F-01 RR: results are unmodifiable; the input scenario is unchanged and shared",
                        SchedulerEngineTest::immutability),
                new Test("TC-ENG-21 (a) 100 processes, burst 100, q=1: 10 000 process slices",
                        SchedulerEngineTest::sliceLimitAccepted),
                new Test("TC-ENG-21 (b) 100 processes, burst 101, q=1: the exact V-SLICES message for k=10100",
                        SchedulerEngineTest::sliceLimitRejected),
                new Test("TC-ENG-21 (c) 100 processes, burst 1000, q=1: rejected in under 50 ms, no trace built",
                        SchedulerEngineTest::sliceLimitFast),
                new Test("TC-ENG-22 an empty scenario: every algorithm rejects it with V-EMPTY-RUN",
                        SchedulerEngineTest::emptyScenario),
                new Test("UNIT engine: processSliceCount follows DES-03 section 8.3", SchedulerEngineTest::sliceCount));
    }

    private static void immutability() {
        Scenario input = Fixtures.f01(2);
        Scenario copy = Fixtures.f01(2);
        SimulationResult r = run(input, AlgorithmType.RR);
        Check.same(input, r.scenario(), "result.scenario() is the input instance");
        Check.unmodifiable(r.slices(), "slices");
        Check.unmodifiable(r.events(), "events");
        Check.unmodifiable(r.queueSnapshots(), "queue snapshots");
        Check.unmodifiable(r.queueSnapshots().get(1).processIds(), "a snapshot's process list");
        Check.unmodifiable(r.processMetrics(), "process metrics");
        Check.unmodifiable(r.scenario().processes(), "the scenario's processes");
        Check.equal(copy, input, "the input scenario equals a pre-built copy afterwards");
    }

    private static Scenario hundred(int burst) {
        List<ProcessSpec> processes = new ArrayList<>();
        for (int k = 1; k <= 100; k++) {
            processes.add(new ProcessSpec("P" + k, 0, burst));
        }
        return new Scenario("TC-ENG-21", processes, 1);
    }

    private static void sliceLimitAccepted() {
        SimulationResult r = run(hundred(100), AlgorithmType.RR);
        Check.equal(10000L, r.slices().stream().filter(s -> s.kind() == SliceKind.PROCESS).count(), "process slices");
    }

    private static void sliceLimitRejected() {
        InvalidScenarioException e = Check.throwsType(InvalidScenarioException.class,
                () -> run(hundred(101), AlgorithmType.RR), "k = 10100");
        Check.equal(List.of(new ValidationError(ValidationError.FIELD_QUANTUM, 0, "Round Robin with quantum 1 would "
                + "create 10100 execution slices; the limit is 10000. Increase the quantum or reduce burst times.")),
                e.errors(), "the V-SLICES error");
    }

    private static void sliceLimitFast() {
        boolean[] scheduled = new boolean[1];
        SchedulingAlgorithm recording = new SchedulingAlgorithm() {
            @Override
            public AlgorithmType type() {
                return AlgorithmType.RR;
            }

            @Override
            public ScheduleTrace schedule(Scenario scenario) {
                scheduled[0] = true;
                return new RoundRobinScheduler().schedule(scenario);
            }
        };
        SchedulerEngine engine = new SchedulerEngine(Map.of(AlgorithmType.RR, recording));
        Scenario scenario = hundred(1000);
        long start = System.nanoTime();
        InvalidScenarioException e = Check.throwsType(InvalidScenarioException.class,
                () -> engine.simulate(scenario, AlgorithmType.RR), "k = 100000");
        long micros = (System.nanoTime() - start) / 1000;
        System.out.println("      [TC-ENG-21 (c)] rejection took " + micros + " microseconds");
        Check.isTrue(micros < 50_000, "rejected in under 50 ms, took " + micros + " microseconds");
        Check.isFalse(scheduled[0], "no trace was built");
        Check.equal("Round Robin with quantum 1 would create 100000 execution slices; the limit is 10000. "
                + "Increase the quantum or reduce burst times.", e.errors().get(0).message(),
                "the message for k=100000");
    }

    private static void emptyScenario() {
        for (AlgorithmType type : AlgorithmType.values()) {
            InvalidScenarioException e = Check.throwsType(InvalidScenarioException.class,
                    () -> run(Scenario.empty(), type), "empty scenario with " + type);
            Check.equal(List.of(new ValidationError(ValidationError.FIELD_PROCESSES, 0, EMPTY_RUN)), e.errors(),
                    type + " V-EMPTY-RUN");
        }
    }

    private static void sliceCount() {
        Check.equal(3L, SchedulerEngine.processSliceCount(Fixtures.f01(2), AlgorithmType.FCFS), "FCFS: n");
        Check.equal(3L, SchedulerEngine.processSliceCount(Fixtures.f01(2), AlgorithmType.SJF), "SJF: n");
        Check.equal(6L, SchedulerEngine.processSliceCount(Fixtures.f01(2), AlgorithmType.RR),
                "RR q=2: ceil(6/2)+ceil(3/2)+ceil(1/2) = 3+2+1");
        Check.equal(10000L, SchedulerEngine.processSliceCount(Fixtures.wMax(), AlgorithmType.RR), "W-MAX RR");
    }
}
