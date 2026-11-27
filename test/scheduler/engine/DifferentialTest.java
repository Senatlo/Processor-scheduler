package scheduler.engine;

import static scheduler.engine.EngineTestSupport.metricRows;
import static scheduler.engine.EngineTestSupport.run;
import static scheduler.engine.EngineTestSupport.trace;

import java.util.List;

import scheduler.model.AlgorithmType;
import scheduler.model.ReadyQueueSnapshot;
import scheduler.model.Scenario;
import scheduler.model.SimulationResult;
import scheduler.testing.Check;
import scheduler.testing.TestSuite;

/** TC-ENG-18 (DEL-05 B7): the engine against the tick-by-tick reference simulator on the seeded scenarios. */
public final class DifferentialTest implements TestSuite {

    @Override
    public String name() {
        return "DifferentialTest";
    }

    @Override
    public List<Test> tests() {
        return List.of(
                new Test("UNIT reference simulator: reproduces F-01 traces and RR metrics of QA-02 sections 4.1-4.3",
                        DifferentialTest::referenceSanity),
                new Test("TC-ENG-18 1000 seeded scenarios per algorithm: engine equals the tick-by-tick reference",
                        DifferentialTest::differential),
                new Test("UNIT 1000 seeded scenarios per algorithm: ready queues equal the reference at every instant",
                        DifferentialTest::queues));
    }

    private static void referenceSanity() {
        Check.equal("P1[0,6) P2[6,9) P3[9,10)", ReferenceSimulator.run(Fixtures.f01(2), AlgorithmType.FCFS).trace(),
                "reference F-01 FCFS");
        Check.equal("P1[0,6) P3[6,7) P2[7,10)", ReferenceSimulator.run(Fixtures.f01(2), AlgorithmType.SJF).trace(),
                "reference F-01 SJF");
        ReferenceSimulator.Outcome rr = ReferenceSimulator.run(Fixtures.f01(2), AlgorithmType.RR);
        Check.equal("P1[0,2) P2[2,4) P3[4,5) P1[5,7) P2[7,8) P1[8,10)", rr.trace(), "reference F-01 RR q=2");
        Check.equal(List.of("P1 0 6 0 10 10 4 0", "P2 1 3 2 8 7 4 1", "P3 2 1 4 5 3 2 2"), rr.metricRows(),
                "reference F-01 RR metrics");
        Check.equal("IDLE[0,2) P1[2,4) P1[4,5) IDLE[5,8) P2[8,10)",
                ReferenceSimulator.run(Fixtures.f02(), AlgorithmType.RR).trace(), "reference F-02 RR (RR-4, idle)");
        Check.equal(List.of(List.of(), List.of("P2"), List.of("P3", "P1")), rr.queueAt().subList(0, 3),
                "reference F-01 RR queues at 0, 1 and 2 (TC-ENG-03)");
        Check.equal(List.of("A", "B"), ReferenceSimulator.run(Fixtures.f03(), AlgorithmType.SJF).queueAt().get(0),
                "reference F-03 SJF queue at 0 in pick order");
    }

    /** UNIT (QA-02 §5.7 "Reference queues"): the engine's ready queue equals the reference's at every instant. */
    private static void queues() {
        for (Scenario scenario : WorkloadGenerator.generate(PropertyTest.SCENARIOS)) {
            for (AlgorithmType type : AlgorithmType.values()) {
                SimulationResult r = run(scenario, type);
                List<List<String>> expected = ReferenceSimulator.run(scenario, type).queueAt();
                List<ReadyQueueSnapshot> snapshots = r.queueSnapshots();
                if (expected.size() != r.makespan() + 1) {
                    throw new AssertionError("reference has " + expected.size() + " instants for Cmax "
                            + r.makespan() + "\n" + WorkloadGenerator.describe(scenario, type));
                }
                int k = -1;
                for (int t = 0; t <= r.makespan(); t++) {
                    while (k + 1 < snapshots.size() && snapshots.get(k + 1).time() <= t) {
                        k++;
                    }
                    List<String> engine = k < 0 ? List.of() : snapshots.get(k).processIds();
                    if (!engine.equals(expected.get(t))) {
                        throw new AssertionError("ready queue at " + t + ": engine " + engine + ", reference "
                                + expected.get(t) + "\n" + WorkloadGenerator.describe(scenario, type));
                    }
                }
            }
        }
    }

    private static void differential() {
        List<Scenario> scenarios = WorkloadGenerator.generate(PropertyTest.SCENARIOS);
        for (Scenario scenario : scenarios) {
            for (AlgorithmType type : AlgorithmType.values()) {
                SimulationResult r = run(scenario, type);
                ReferenceSimulator.Outcome expected = ReferenceSimulator.run(scenario, type);
                if (!expected.trace().equals(trace(r.slices())) || !expected.metricRows().equals(metricRows(r))) {
                    throw new AssertionError("engine and reference differ\n  engine:    " + trace(r.slices())
                            + "\n  reference: " + expected.trace() + "\n  engine metrics:    " + metricRows(r)
                            + "\n  reference metrics: " + expected.metricRows() + "\n"
                            + WorkloadGenerator.describe(scenario, type));
                }
            }
        }
        System.out.println("      [TC-ENG-18] seed " + WorkloadGenerator.SEED + ": " + scenarios.size()
                + " scenarios x 3 algorithms equal to the reference simulator");
    }
}
