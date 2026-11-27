package scheduler.engine;

import static scheduler.engine.EngineTestSupport.run;

import java.util.ArrayList;
import java.util.List;

import scheduler.model.AlgorithmType;
import scheduler.model.ProcessStatus;
import scheduler.model.SimulationResult;
import scheduler.model.TimelineSnapshot;
import scheduler.testing.Check;
import scheduler.testing.TestSuite;

/** TC-PLAY-09 (DEL-05 B9): the QA-02 §4.3 and §4.6 playback-view tables, row by row. */
public final class SnapshotCalculatorTest implements TestSuite {

    @Override
    public String name() {
        return "SnapshotCalculatorTest";
    }

    @Override
    public List<Test> tests() {
        return List.of(
                new Test("TC-PLAY-09 F-01 RR q=2 at t=0..10: the QA-02 section 4.3 view table",
                        SnapshotCalculatorTest::f01),
                new Test("TC-PLAY-09 F-02 RR q=2 at t=0,2,3,4,5,8,10: the QA-02 section 4.6 view table",
                        SnapshotCalculatorTest::f02),
                new Test("UNIT snapshots: t outside [0, Cmax] is rejected", SnapshotCalculatorTest::preconditions));
    }

    private static void f01() {
        SimulationResult r = run(Fixtures.f01(2), AlgorithmType.RR);
        List<String> expected = List.of(
                "0 | Running P1 | [] | P1 Running 6, P2 Not Arrived 3, P3 Not Arrived 1 | 2",
                "1 | Running P1 | [P2] | P1 Running 5, P2 Ready 3, P3 Not Arrived 1 | 3",
                "2 | Running P2 | [P3, P1] | P1 Ready 4, P2 Running 3, P3 Ready 1 | 7",
                "3 | Running P2 | [P3, P1] | P1 Ready 4, P2 Running 2, P3 Ready 1 | 7",
                "4 | Running P3 | [P1, P2] | P1 Ready 4, P2 Ready 1, P3 Running 1 | 10",
                "5 | Running P1 | [P2] | P1 Running 4, P2 Ready 1, P3 Completed 0 | 12",
                "6 | Running P1 | [P2] | P1 Running 3, P2 Ready 1, P3 Completed 0 | 12",
                "7 | Running P2 | [P1] | P1 Ready 2, P2 Running 1, P3 Completed 0 | 15",
                "8 | Running P1 | [] | P1 Running 2, P2 Completed 0, P3 Completed 0 | 17",
                "9 | Running P1 | [] | P1 Running 1, P2 Completed 0, P3 Completed 0 | 17",
                "10 | Finished | [] | P1 Completed 0, P2 Completed 0, P3 Completed 0 | 19");
        List<String> actual = new ArrayList<>();
        for (int t = 0; t <= 10; t++) {
            actual.add(row(SnapshotCalculator.at(r, t)));
        }
        Check.equal(expected, actual, "F-01 RR q=2 view table");
    }

    private static void f02() {
        SimulationResult r = run(Fixtures.f02(), AlgorithmType.RR);
        List<String> expected = List.of(
                "0 | Idle | [] | P1 Not Arrived 3, P2 Not Arrived 2 | 1",
                "2 | Running P1 | [] | P1 Running 3, P2 Not Arrived 2 | 3",
                "3 | Running P1 | [] | P1 Running 2, P2 Not Arrived 2 | 3",
                "4 | Running P1 | [] | P1 Running 1, P2 Not Arrived 2 | 6",
                "5 | Idle | [] | P1 Completed 0, P2 Not Arrived 2 | 8",
                "8 | Running P2 | [] | P1 Completed 0, P2 Running 2 | 10",
                "10 | Finished | [] | P1 Completed 0, P2 Completed 0 | 12");
        List<String> actual = new ArrayList<>();
        for (int t : new int[] {0, 2, 3, 4, 5, 8, 10}) {
            actual.add(row(SnapshotCalculator.at(r, t)));
        }
        Check.equal(expected, actual, "F-02 RR q=2 view table");
    }

    private static void preconditions() {
        SimulationResult r = run(Fixtures.f01(2), AlgorithmType.RR);
        Check.throwsType(IllegalArgumentException.class, () -> SnapshotCalculator.at(r, -1), "t = -1");
        Check.throwsType(IllegalArgumentException.class, () -> SnapshotCalculator.at(r, 11), "t = Cmax + 1");
    }

    /** "t | CPU | queue | states and remaining | visible events", as in the QA-02 view tables. */
    private static String row(TimelineSnapshot s) {
        String cpu = s.finished() ? "Finished" : s.idle() ? "Idle" : "Running " + s.runningProcessId();
        List<String> states = new ArrayList<>();
        for (ProcessStatus p : s.processes()) {
            states.add(p.processId() + " " + p.state().label() + " " + p.remaining());
        }
        return s.time() + " | " + cpu + " | " + s.readyQueue() + " | " + String.join(", ", states) + " | "
                + s.visibleEventCount();
    }
}
