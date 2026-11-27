package scheduler.engine;

import static scheduler.engine.EngineTestSupport.eventRows;
import static scheduler.engine.EngineTestSupport.expect;
import static scheduler.engine.EngineTestSupport.run;
import static scheduler.engine.EngineTestSupport.snapshots;
import static scheduler.engine.EngineTestSupport.totals;
import static scheduler.engine.EngineTestSupport.trace;

import java.util.List;

import scheduler.model.AlgorithmType;
import scheduler.model.EventType;
import scheduler.model.SimulationResult;
import scheduler.testing.Check;
import scheduler.testing.TestSuite;

/** Round Robin cases of QA-02 §5.1 (DEL-05 B5): TC-ENG-03…06, 09, 10, 14 and 15 for RR. */
public final class RoundRobinSchedulerTest implements TestSuite {

    private static final String F01_TRACE = "P1[0,2) P2[2,4) P3[4,5) P1[5,7) P2[7,8) P1[8,10)";

    @Override
    public String name() {
        return "RoundRobinSchedulerTest";
    }

    @Override
    public List<Test> tests() {
        return List.of(
                new Test("TC-ENG-03 F-01 RR q=2: slices, metrics 20/10/3, 6 dispatches, queue [P3, P1] at t=2",
                        RoundRobinSchedulerTest::f01q2),
                new Test("TC-ENG-04 F-01 RR q=1: 10 separate slices, totals 18/8/1", RoundRobinSchedulerTest::f01q1),
                new Test("TC-ENG-05 F-01 RR q=10: the FCFS slices and metrics, no QE or RQ, RR dispatch messages",
                        RoundRobinSchedulerTest::f01q10),
                new Test("TC-ENG-06 F-02 all three: idle gaps, RR slices [2,4) and [4,5), utilisation 50, "
                        + "throughput 0.2", RoundRobinSchedulerTest::f02),
                new Test("TC-ENG-09 F-05 all three: initial idle time, utilisation 62.5, throughput 0.125",
                        RoundRobinSchedulerTest::f05),
                new Test("TC-ENG-10 F-06 RR q=2: the boundary arrival goes before the requeue; P2 waits 0",
                        RoundRobinSchedulerTest::f06),
                new Test("TC-ENG-14 F-01 RR q=2: the 19 events of QA-02 section 4.3, exactly",
                        RoundRobinSchedulerTest::events),
                new Test("TC-ENG-15 F-01 RR q=2: ready-queue snapshots of QA-02 section 4.3",
                        RoundRobinSchedulerTest::queues));
    }

    private static void f01q2() {
        SimulationResult r = run(Fixtures.f01(2), AlgorithmType.RR);
        expect(r, "F-01 RR q=2", F01_TRACE, "P1 0 6 0 10 10 4 0", "P2 1 3 2 8 7 4 1", "P3 2 1 4 5 3 2 2");
        totals(r, "F-01 RR q=2", 20, 10, 3);
        Check.equal(6, r.summary().dispatchCount(), "dispatches");
        Check.equal(List.of("P3", "P1"), r.queueSnapshots().stream().filter(s -> s.time() == 2).findFirst()
                .orElseThrow().processIds(), "queue after all events at t=2");
        Check.isFalse("P1[0,2) P2[2,4) P1[4,6) P3[6,7) P2[7,8) P1[8,10)".equals(trace(r.slices())),
                "not the reversed-rule trace");
    }

    private static void f01q1() {
        SimulationResult r = run(Fixtures.f01(1), AlgorithmType.RR);
        expect(r, "F-01 RR q=1", "P1[0,1) P2[1,2) P1[2,3) P3[3,4) P2[4,5) P1[5,6) P2[6,7) P1[7,8) P1[8,9) P1[9,10)",
                "P1 0 6 0 10 10 4 0", "P2 1 3 1 7 6 3 0", "P3 2 1 3 4 2 1 1");
        totals(r, "F-01 RR q=1", 18, 8, 1);
        Check.equal(10, r.summary().dispatchCount(), "dispatches");
    }

    private static void f01q10() {
        SimulationResult rr = run(Fixtures.f01(10), AlgorithmType.RR);
        expect(rr, "F-01 RR q=10", "P1[0,6) P2[6,9) P3[9,10)",
                "P1 0 6 0 6 6 0 0", "P2 1 3 6 9 8 5 5", "P3 2 1 9 10 8 7 7");
        Check.isTrue(rr.events().stream().noneMatch(e -> e.type() == EventType.QUANTUM_EXPIRED
                || e.type() == EventType.REQUEUE), "no QUANTUM_EXPIRED or REQUEUE events");
        Check.isTrue(eventRows(rr).contains("1|0|DISPATCH|P1|CPU dispatches P1 from the front of the ready queue for "
                + "up to 10 time units (remaining 6)."), "the RR dispatch template with 10 time units");
    }

    private static void f02() {
        String fcfsTrace = "IDLE[0,2) P1[2,5) IDLE[5,8) P2[8,10)";
        String[] rows = {"P1 2 3 2 5 3 0 0", "P2 8 2 8 10 2 0 0"};
        expect(run(Fixtures.f02(), AlgorithmType.FCFS), "F-02 FCFS", fcfsTrace, rows);
        expect(run(Fixtures.f02(), AlgorithmType.SJF), "F-02 SJF", fcfsTrace, rows);
        SimulationResult rr = run(Fixtures.f02(), AlgorithmType.RR);
        expect(rr, "F-02 RR", "IDLE[0,2) P1[2,4) P1[4,5) IDLE[5,8) P2[8,10)", rows);
        Check.equal(3, rr.summary().dispatchCount(), "RR dispatches");
        Check.equal(List.of("0 CPU_IDLE -", "2 ARRIVAL P1", "2 DISPATCH P1", "4 QUANTUM_EXPIRED P1", "4 REQUEUE P1",
                "4 DISPATCH P1", "5 COMPLETION P1", "5 CPU_IDLE -", "8 ARRIVAL P2", "8 DISPATCH P2",
                "10 COMPLETION P2", "10 SIMULATION_END -"), rr.events().stream()
                .map(e -> e.time() + " " + e.type() + " " + (e.processId() == null ? "-" : e.processId())).toList(),
                "the 12 RR events of QA-02 section 4.6");
        Check.equal(50.0, rr.summary().cpuUtilizationPercent(), "utilisation");
        Check.equal(0.2, rr.summary().throughput(), "throughput (2/10)");
    }

    private static void f05() {
        String[] rows = {"P1 3 5 3 8 5 0 0"};
        expect(run(Fixtures.f05(), AlgorithmType.FCFS), "F-05 FCFS", "IDLE[0,3) P1[3,8)", rows);
        expect(run(Fixtures.f05(), AlgorithmType.SJF), "F-05 SJF", "IDLE[0,3) P1[3,8)", rows);
        SimulationResult rr = run(Fixtures.f05(), AlgorithmType.RR);
        expect(rr, "F-05 RR", "IDLE[0,3) P1[3,5) P1[5,7) P1[7,8)", rows);
        Check.equal(3, rr.summary().dispatchCount(), "RR dispatches");
        Check.equal(8, rr.makespan(), "Cmax");
        Check.equal(3, rr.summary().idleTime(), "idle time");
        Check.equal(62.5, rr.summary().cpuUtilizationPercent(), "utilisation");
        Check.equal(0.125, rr.summary().throughput(), "throughput (1/8)");
    }

    private static void f06() {
        SimulationResult r = run(Fixtures.f06(), AlgorithmType.RR);
        expect(r, "F-06 RR q=2", "P1[0,2) P2[2,3) P1[3,5)", "P1 0 4 0 5 5 1 0", "P2 2 1 2 3 1 0 0");
        totals(r, "F-06 RR q=2", 6, 1, 0);
    }

    private static void events() {
        Check.equal(List.of(
                "0|0|ARRIVAL|P1|P1 arrives (burst 6) and joins the ready queue.",
                "1|0|DISPATCH|P1|CPU dispatches P1 from the front of the ready queue for up to 2 time units "
                        + "(remaining 6).",
                "2|1|ARRIVAL|P2|P2 arrives (burst 3) and joins the ready queue.",
                "3|2|QUANTUM_EXPIRED|P1|P1 used its full quantum of 2; 4 time units remain.",
                "4|2|ARRIVAL|P3|P3 arrives (burst 1) and joins the ready queue.",
                "5|2|REQUEUE|P1|P1 moves to the back of the ready queue.",
                "6|2|DISPATCH|P2|CPU dispatches P2 from the front of the ready queue for up to 2 time units "
                        + "(remaining 3).",
                "7|4|QUANTUM_EXPIRED|P2|P2 used its full quantum of 2; 1 time unit remains.",
                "8|4|REQUEUE|P2|P2 moves to the back of the ready queue.",
                "9|4|DISPATCH|P3|CPU dispatches P3 from the front of the ready queue for up to 2 time units "
                        + "(remaining 1).",
                "10|5|COMPLETION|P3|P3 completes (turnaround 3, waiting 2).",
                "11|5|DISPATCH|P1|CPU dispatches P1 from the front of the ready queue for up to 2 time units "
                        + "(remaining 4).",
                "12|7|QUANTUM_EXPIRED|P1|P1 used its full quantum of 2; 2 time units remain.",
                "13|7|REQUEUE|P1|P1 moves to the back of the ready queue.",
                "14|7|DISPATCH|P2|CPU dispatches P2 from the front of the ready queue for up to 2 time units "
                        + "(remaining 1).",
                "15|8|COMPLETION|P2|P2 completes (turnaround 7, waiting 4).",
                "16|8|DISPATCH|P1|CPU dispatches P1 from the front of the ready queue for up to 2 time units "
                        + "(remaining 2).",
                "17|10|COMPLETION|P1|P1 completes (turnaround 10, waiting 4).",
                "18|10|SIMULATION_END|-|All 3 processes have completed. Makespan 10."),
                eventRows(run(Fixtures.f01(2), AlgorithmType.RR)), "F-01 RR q=2 events");
    }

    private static void queues() {
        Check.equal("0:[] 1:[P2] 2:[P3, P1] 4:[P1, P2] 5:[P2] 7:[P1] 8:[] 10:[]",
                snapshots(run(Fixtures.f01(2), AlgorithmType.RR)), "F-01 RR q=2 snapshots");
    }
}
