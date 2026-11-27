package scheduler.engine;

import java.util.List;
import java.util.Locale;

import scheduler.model.AlgorithmType;
import scheduler.model.Scenario;
import scheduler.model.SimulationResult;
import scheduler.model.SliceKind;
import scheduler.testing.Check;
import scheduler.testing.TestSuite;

/** Performance cases (DEL-05 B10): TC-ENG-20 and TC-PLAY-11 on W-MAX. Timings are printed for QA-05 §3. */
public final class PerformanceTest implements TestSuite {

    @Override
    public String name() {
        return "PerformanceTest";
    }

    @Override
    public List<Test> tests() {
        return List.of(
                new Test("TC-ENG-20 W-MAX: all three complete; RR has 10 000 process slices; each run under 1000 ms",
                        PerformanceTest::wMaxSimulation),
                new Test("TC-PLAY-11 W-MAX RR: 1000 evenly spaced snapshots, each under 20 ms",
                        PerformanceTest::wMaxSnapshots));
    }

    private static void wMaxSimulation() {
        Scenario w = Fixtures.wMax();
        SchedulerEngine engine = new SchedulerEngine(); // a fresh engine, so the first run is measured cold
        for (AlgorithmType type : AlgorithmType.values()) {
            long first = timed(() -> engine.simulate(w, type));
            long warm = timed(() -> engine.simulate(w, type));
            System.out.println(String.format(Locale.ROOT,
                    "      [TC-ENG-20] W-MAX %s: first run %.1f ms, warm run %.1f ms", type.code(), first / 1e6,
                    warm / 1e6));
            Check.isTrue(first < 1_000_000_000L && warm < 1_000_000_000L, type + " runs in under 1000 ms");
        }
        SimulationResult rr = engine.simulate(w, AlgorithmType.RR);
        Check.equal(10000L, rr.slices().stream().filter(s -> s.kind() == SliceKind.PROCESS).count(),
                "RR process slices");
    }

    private static void wMaxSnapshots() {
        SimulationResult rr = new SchedulerEngine().simulate(Fixtures.wMax(), AlgorithmType.RR);
        int makespan = rr.makespan();
        long worst = 0;
        for (int k = 0; k < 1000; k++) {
            int t = (int) ((long) k * makespan / 999);
            worst = Math.max(worst, timed(() -> SnapshotCalculator.at(rr, t)));
        }
        System.out.println(String.format(Locale.ROOT,
                "      [TC-PLAY-11] W-MAX RR (Cmax %d): slowest of 1000 snapshots %.3f ms", makespan, worst / 1e6));
        Check.isTrue(worst < 20_000_000L, "every snapshot under 20 ms; slowest " + worst + " ns");
    }

    private static long timed(Runnable action) {
        long start = System.nanoTime();
        action.run();
        return System.nanoTime() - start;
    }
}
