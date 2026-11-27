package scheduler.engine;

import static scheduler.engine.EngineTestSupport.eventRows;
import static scheduler.engine.EngineTestSupport.expect;
import static scheduler.engine.EngineTestSupport.run;
import static scheduler.engine.EngineTestSupport.totals;

import java.util.List;

import scheduler.model.AlgorithmType;
import scheduler.model.Scenario;
import scheduler.model.SimulationResult;
import scheduler.model.SliceKind;
import scheduler.testing.Check;
import scheduler.testing.TestSuite;

/** Fixtures under all three algorithms (DEL-05 B5): TC-ENG-07, 08, 11, 12, 13 and 16. */
public final class CrossAlgorithmFixtureTest implements TestSuite {

    @Override
    public String name() {
        return "CrossAlgorithmFixtureTest";
    }

    @Override
    public List<Test> tests() {
        return List.of(
                new Test("TC-ENG-07 F-03 all three: simultaneous arrivals, traces and metrics",
                        CrossAlgorithmFixtureTest::f03),
                new Test("TC-ENG-08 F-04 all three: SJF picks Y before Z; FCFS follows arrival time",
                        CrossAlgorithmFixtureTest::f04),
                new Test("TC-ENG-11 F-07 all three: the convoy table", CrossAlgorithmFixtureTest::f07),
                new Test("TC-ENG-12 F-08 and F-11 all three: traces and metrics; F-08 has no idle or empty slice",
                        CrossAlgorithmFixtureTest::f08f11),
                new Test("TC-ENG-13 F-09 and F-10 all three: traces and metrics", CrossAlgorithmFixtureTest::f09f10),
                new Test("TC-ENG-16 F-01 to F-11, every algorithm, run twice: equal results",
                        CrossAlgorithmFixtureTest::determinism));
    }

    private static void f03() {
        SimulationResult fcfs = run(Fixtures.f03(), AlgorithmType.FCFS);
        expect(fcfs, "F-03 FCFS", "A[0,4) B[4,8) C[8,10)", "A 0 4 0 4 4 0 0", "B 0 4 4 8 8 4 4", "C 0 2 8 10 10 8 8");
        totals(fcfs, "F-03 FCFS", 22, 12, 12);
        SimulationResult sjf = run(Fixtures.f03(), AlgorithmType.SJF);
        expect(sjf, "F-03 SJF", "C[0,2) A[2,6) B[6,10)", "A 0 4 2 6 6 2 2", "B 0 4 6 10 10 6 6", "C 0 2 0 2 2 0 0");
        totals(sjf, "F-03 SJF", 18, 8, 8);
        SimulationResult rr = run(Fixtures.f03(), AlgorithmType.RR);
        expect(rr, "F-03 RR", "A[0,2) B[2,4) C[4,6) A[6,8) B[8,10)",
                "A 0 4 0 8 8 4 0", "B 0 4 2 10 10 6 2", "C 0 2 4 6 6 4 4");
        totals(rr, "F-03 RR", 24, 14, 6);
    }

    private static void f04() {
        String[] rows = {"X 0 5 0 5 5 0 0", "Z 2 2 7 9 7 5 5", "Y 1 2 5 7 6 4 4"};
        SimulationResult fcfs = run(Fixtures.f04(), AlgorithmType.FCFS);
        expect(fcfs, "F-04 FCFS", "X[0,5) Y[5,7) Z[7,9)", rows);
        totals(fcfs, "F-04 FCFS", 18, 9, 9);
        Check.equal(9, fcfs.makespan(), "Cmax");
        expect(run(Fixtures.f04(), AlgorithmType.SJF), "F-04 SJF", "X[0,5) Y[5,7) Z[7,9)", rows);
        SimulationResult rr = run(Fixtures.f04(), AlgorithmType.RR);
        expect(rr, "F-04 RR", "X[0,2) Y[2,4) Z[4,6) X[6,8) X[8,9)", "X 0 5 0 9 9 4 0", "Z 2 2 4 6 4 2 2",
                "Y 1 2 2 4 3 1 1");
        totals(rr, "F-04 RR", 16, 7, 3);
    }

    private static void f07() {
        SimulationResult fcfs = run(Fixtures.f07(), AlgorithmType.FCFS);
        expect(fcfs, "F-07 FCFS", "L[0,8) A[8,9) B[9,10) C[10,11)",
                "L 0 8 0 8 8 0 0", "A 0 1 8 9 9 8 8", "B 0 1 9 10 10 9 9", "C 0 1 10 11 11 10 10");
        totals(fcfs, "F-07 FCFS", 38, 27, 27);
        SimulationResult sjf = run(Fixtures.f07(), AlgorithmType.SJF);
        expect(sjf, "F-07 SJF", "A[0,1) B[1,2) C[2,3) L[3,11)",
                "L 0 8 3 11 11 3 3", "A 0 1 0 1 1 0 0", "B 0 1 1 2 2 1 1", "C 0 1 2 3 3 2 2");
        totals(sjf, "F-07 SJF", 17, 6, 6);
        SimulationResult rr = run(Fixtures.f07(), AlgorithmType.RR);
        expect(rr, "F-07 RR", "L[0,2) A[2,3) B[3,4) C[4,5) L[5,7) L[7,9) L[9,11)",
                "L 0 8 0 11 11 3 0", "A 0 1 2 3 3 2 2", "B 0 1 3 4 4 3 3", "C 0 1 4 5 5 4 4");
        totals(rr, "F-07 RR", 23, 12, 9);
        Check.equal(List.of(4, 4, 7), List.of(fcfs.summary().dispatchCount(), sjf.summary().dispatchCount(),
                rr.summary().dispatchCount()), "dispatches");
        Check.equal(11, rr.makespan(), "Cmax");
    }

    private static void f08f11() {
        for (AlgorithmType type : AlgorithmType.values()) {
            SimulationResult f08 = run(Fixtures.f08(), type);
            expect(f08, "F-08 " + type, "P1[0,2) P2[2,4)", "P1 0 2 0 2 2 0 0", "P2 2 2 2 4 2 0 0");
            Check.isTrue(f08.slices().stream().noneMatch(s -> s.kind() == SliceKind.IDLE), "F-08 has no idle slice");
            Check.equal(List.of("COMPLETION|P1", "ARRIVAL|P2", "DISPATCH|P2"), eventRows(f08).subList(2, 5).stream()
                    .map(row -> row.split("\\|")[2] + "|" + row.split("\\|")[3]).toList(), "F-08 " + type + " at t=2");
        }
        SimulationResult fcfs = run(Fixtures.f11(), AlgorithmType.FCFS);
        expect(fcfs, "F-11 FCFS", "P1[0,2) P2[2,7) P3[7,8)",
                "P1 0 2 0 2 2 0 0", "P2 1 5 2 7 6 1 1", "P3 2 1 7 8 6 5 5");
        totals(fcfs, "F-11 FCFS", 14, 6, 6);
        SimulationResult sjf = run(Fixtures.f11(), AlgorithmType.SJF);
        expect(sjf, "F-11 SJF", "P1[0,2) P3[2,3) P2[3,8)", "P1 0 2 0 2 2 0 0", "P2 1 5 3 8 7 2 2", "P3 2 1 2 3 1 0 0");
        SimulationResult rr = run(Fixtures.f11(), AlgorithmType.RR);
        expect(rr, "F-11 RR", "P1[0,2) P2[2,4) P3[4,5) P2[5,7) P2[7,8)",
                "P1 0 2 0 2 2 0 0", "P2 1 5 2 8 7 2 1", "P3 2 1 4 5 3 2 2");
        totals(rr, "F-11 RR", 12, 4, 3);
        Check.equal(5, rr.summary().dispatchCount(), "F-11 RR dispatches");
        Check.equal(List.of(8, 8, 8), List.of(fcfs.makespan(), sjf.makespan(), rr.makespan()), "F-11 Cmax");
    }

    private static void f09f10() {
        String fcfsTrace = "IDLE[0,2) P1[2,5) P2[5,7) IDLE[7,12) P3[12,16)";
        String[] fcfsRows = {"P1 2 3 2 5 3 0 0", "P2 4 2 5 7 3 1 1", "P3 12 4 12 16 4 0 0"};
        expect(run(Fixtures.f09(), AlgorithmType.FCFS), "F-09 FCFS", fcfsTrace, fcfsRows);
        expect(run(Fixtures.f09(), AlgorithmType.SJF), "F-09 SJF", fcfsTrace, fcfsRows);
        SimulationResult rr = run(Fixtures.f09(), AlgorithmType.RR);
        expect(rr, "F-09 RR", "IDLE[0,2) P1[2,4) P2[4,6) P1[6,7) IDLE[7,12) P3[12,14) P3[14,16)",
                "P1 2 3 2 7 5 2 0", "P2 4 2 4 6 2 0 0", "P3 12 4 12 16 4 0 0");
        totals(rr, "F-09 RR", 11, 2, 0);
        Check.equal(16, rr.makespan(), "F-09 Cmax");
        Check.equal(56.25, rr.summary().cpuUtilizationPercent(), "F-09 utilisation (9/16)");
        Check.equal(0.1875, rr.summary().throughput(), "F-09 throughput (3/16)");

        SimulationResult fcfs = run(Fixtures.f10(), AlgorithmType.FCFS);
        expect(fcfs, "F-10 FCFS", "P1[0,5) P2[5,8) P3[8,16) P4[16,22) P5[22,24)", "P1 0 5 0 5 5 0 0",
                "P2 1 3 5 8 7 4 4", "P3 2 8 8 16 14 6 6", "P4 3 6 16 22 19 13 13", "P5 4 2 22 24 20 18 18");
        totals(fcfs, "F-10 FCFS", 65, 41, 41);
        SimulationResult sjf = run(Fixtures.f10(), AlgorithmType.SJF);
        expect(sjf, "F-10 SJF", "P1[0,5) P5[5,7) P2[7,10) P4[10,16) P3[16,24)", "P1 0 5 0 5 5 0 0",
                "P2 1 3 7 10 9 6 6", "P3 2 8 16 24 22 14 14", "P4 3 6 10 16 13 7 7", "P5 4 2 5 7 3 1 1");
        totals(sjf, "F-10 SJF", 52, 28, 28);
        SimulationResult rr10 = run(Fixtures.f10(), AlgorithmType.RR);
        expect(rr10, "F-10 RR q=3", "P1[0,3) P2[3,6) P3[6,9) P4[9,12) P1[12,14) P5[14,16) P3[16,19) P4[19,22) "
                + "P3[22,24)", "P1 0 5 0 14 14 9 0", "P2 1 3 3 6 5 2 2", "P3 2 8 6 24 22 14 4", "P4 3 6 9 22 19 13 6",
                "P5 4 2 14 16 12 10 10");
        totals(rr10, "F-10 RR q=3", 72, 48, 22);
        Check.equal(9, rr10.summary().dispatchCount(), "F-10 RR dispatches");
    }

    private static void determinism() {
        List<Scenario> fixtures = List.of(Fixtures.f01(2), Fixtures.f02(), Fixtures.f03(), Fixtures.f04(),
                Fixtures.f05(), Fixtures.f06(), Fixtures.f07(), Fixtures.f08(), Fixtures.f09(), Fixtures.f10(),
                Fixtures.f11());
        for (Scenario scenario : fixtures) {
            for (AlgorithmType type : AlgorithmType.values()) {
                Check.equal(run(scenario, type), run(scenario, type), scenario.name() + " " + type + " twice");
            }
        }
    }
}
