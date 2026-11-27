package scheduler.engine;

import static scheduler.engine.EngineTestSupport.dispatchRows;
import static scheduler.engine.EngineTestSupport.eventRows;
import static scheduler.engine.EngineTestSupport.expect;
import static scheduler.engine.EngineTestSupport.run;
import static scheduler.engine.EngineTestSupport.snapshots;
import static scheduler.engine.EngineTestSupport.totals;

import java.util.List;

import scheduler.model.AlgorithmType;
import scheduler.model.SimulationResult;
import scheduler.testing.Check;
import scheduler.testing.TestSuite;

/** FCFS cases of QA-02 §5.1 (DEL-05 B1): TC-ENG-01, 12 (F-08), 14, 15 and 23 for FCFS. */
public final class FcfsSchedulerTest implements TestSuite {

    @Override
    public String name() {
        return "FcfsSchedulerTest";
    }

    @Override
    public List<Test> tests() {
        return List.of(
                new Test("TC-ENG-01 F-01 FCFS: slices, metrics, totals 22/12/12, Cmax 10, 3 dispatches",
                        FcfsSchedulerTest::f01),
                new Test("TC-ENG-14 F-01 FCFS: the 10 events of QA-02 section 4.1, exactly", FcfsSchedulerTest::events),
                new Test("TC-ENG-15 F-01 FCFS: ready-queue snapshots of QA-02 section 4.1", FcfsSchedulerTest::queues),
                new Test("TC-ENG-23 F-03 FCFS: tie notes on A and B, none on C", FcfsSchedulerTest::tieNotes),
                new Test("TC-ENG-12 F-08 FCFS: no idle or empty slice; at t=2 the order is C P1, A P2, D P2",
                        FcfsSchedulerTest::f08));
    }

    private static void f01() {
        SimulationResult r = run(Fixtures.f01(2), AlgorithmType.FCFS);
        expect(r, "F-01 FCFS", "P1[0,6) P2[6,9) P3[9,10)",
                "P1 0 6 0 6 6 0 0", "P2 1 3 6 9 8 5 5", "P3 2 1 9 10 8 7 7");
        totals(r, "F-01 FCFS", 22, 12, 12);
        Check.equal(10, r.makespan(), "Cmax");
        Check.equal(3, r.summary().dispatchCount(), "dispatches");
        Check.equal(10, r.summary().busyTime(), "busy time");
        Check.equal(0, r.summary().idleTime(), "idle time");
        Check.equal(100.0, r.summary().cpuUtilizationPercent(), "utilisation");
        Check.equal(0.3, r.summary().throughput(), "throughput (3/10)");
    }

    private static void events() {
        Check.equal(List.of(
                "0|0|ARRIVAL|P1|P1 arrives (burst 6) and joins the ready queue.",
                "1|0|DISPATCH|P1|CPU dispatches P1: FCFS selects the earliest-arriving ready process (arrival 0).",
                "2|1|ARRIVAL|P2|P2 arrives (burst 3) and joins the ready queue.",
                "3|2|ARRIVAL|P3|P3 arrives (burst 1) and joins the ready queue.",
                "4|6|COMPLETION|P1|P1 completes (turnaround 6, waiting 0).",
                "5|6|DISPATCH|P2|CPU dispatches P2: FCFS selects the earliest-arriving ready process (arrival 1).",
                "6|9|COMPLETION|P2|P2 completes (turnaround 8, waiting 5).",
                "7|9|DISPATCH|P3|CPU dispatches P3: FCFS selects the earliest-arriving ready process (arrival 2).",
                "8|10|COMPLETION|P3|P3 completes (turnaround 8, waiting 7).",
                "9|10|SIMULATION_END|-|All 3 processes have completed. Makespan 10."),
                eventRows(run(Fixtures.f01(2), AlgorithmType.FCFS)), "F-01 FCFS events");
    }

    private static void queues() {
        Check.equal("0:[] 1:[P2] 2:[P2, P3] 6:[P3] 9:[] 10:[]", snapshots(run(Fixtures.f01(2), AlgorithmType.FCFS)),
                "F-01 FCFS snapshots");
    }

    private static void tieNotes() {
        // The complete DISPATCH list (QA-02 section 4.7): notes on A and B only, and no other dispatch.
        Check.equal(List.of(
                "0|DISPATCH|A|CPU dispatches A: FCFS selects the earliest-arriving ready process (arrival 0); "
                        + "tie on arrival time broken by input order.",
                "4|DISPATCH|B|CPU dispatches B: FCFS selects the earliest-arriving ready process (arrival 0); "
                        + "tie on arrival time broken by input order.",
                "8|DISPATCH|C|CPU dispatches C: FCFS selects the earliest-arriving ready process (arrival 0)."),
                dispatchRows(run(Fixtures.f03(), AlgorithmType.FCFS)), "F-03 FCFS dispatches");
    }

    private static void f08() {
        SimulationResult r = run(Fixtures.f08(), AlgorithmType.FCFS);
        expect(r, "F-08 FCFS", "P1[0,2) P2[2,4)", "P1 0 2 0 2 2 0 0", "P2 2 2 2 4 2 0 0");
        Check.equal(List.of(
                "2|2|COMPLETION|P1|P1 completes (turnaround 2, waiting 0).",
                "3|2|ARRIVAL|P2|P2 arrives (burst 2) and joins the ready queue.",
                "4|2|DISPATCH|P2|CPU dispatches P2: FCFS selects the earliest-arriving ready process (arrival 2)."),
                eventRows(r).subList(2, 5), "the events at t=2");
    }
}
