package scheduler.engine;

import static scheduler.engine.EngineTestSupport.dispatchRows;
import static scheduler.engine.EngineTestSupport.eventRows;
import static scheduler.engine.EngineTestSupport.expect;
import static scheduler.engine.EngineTestSupport.run;
import static scheduler.engine.EngineTestSupport.snapshots;
import static scheduler.engine.EngineTestSupport.totals;
import static scheduler.engine.EngineTestSupport.trace;

import java.util.List;

import scheduler.model.AlgorithmType;
import scheduler.model.SimulationResult;
import scheduler.testing.Check;
import scheduler.testing.TestSuite;

/** SJF cases of QA-02 §5.1 (DEL-05 B4): TC-ENG-02, 12 (F-11), 15 and 23 for SJF. */
public final class SjfSchedulerTest implements TestSuite {

    @Override
    public String name() {
        return "SjfSchedulerTest";
    }

    @Override
    public List<Test> tests() {
        return List.of(
                new Test("TC-ENG-02 F-01 SJF: slices, metrics, totals 20/10/10", SjfSchedulerTest::f01),
                new Test("TC-ENG-15 F-01 SJF: snapshots list the next pick first", SjfSchedulerTest::queues),
                new Test("TC-ENG-23 F-03 and F-04 SJF: exact tie notes; other dispatches have none",
                        SjfSchedulerTest::tieNotes),
                new Test("TC-ENG-12 F-11 SJF: P3 arriving exactly at the decision instant t=2 is chosen",
                        SjfSchedulerTest::f11));
    }

    private static void f01() {
        SimulationResult r = run(Fixtures.f01(2), AlgorithmType.SJF);
        expect(r, "F-01 SJF", "P1[0,6) P3[6,7) P2[7,10)",
                "P1 0 6 0 6 6 0 0", "P2 1 3 7 10 9 6 6", "P3 2 1 6 7 5 4 4");
        totals(r, "F-01 SJF", 20, 10, 10);
        Check.equal(10, r.makespan(), "Cmax");
        Check.equal(3, r.summary().dispatchCount(), "dispatches");
    }

    private static void queues() {
        Check.equal("0:[] 1:[P2] 2:[P3, P2] 6:[P2] 7:[] 10:[]", snapshots(run(Fixtures.f01(2), AlgorithmType.SJF)),
                "F-01 SJF snapshots");
    }

    private static void tieNotes() {
        // The complete DISPATCH lists (QA-02 sections 4.7 and 4.8): one note each, and no other dispatch.
        String sjf = "SJF selects the shortest burst among ready processes";
        Check.equal(List.of(
                "0|DISPATCH|C|CPU dispatches C: " + sjf + " (burst 2).",
                "2|DISPATCH|A|CPU dispatches A: " + sjf + " (burst 4); tie on burst and arrival broken by input order.",
                "6|DISPATCH|B|CPU dispatches B: " + sjf + " (burst 4)."),
                dispatchRows(run(Fixtures.f03(), AlgorithmType.SJF)), "F-03 SJF dispatches");
        Check.equal(List.of(
                "0|DISPATCH|X|CPU dispatches X: " + sjf + " (burst 5).",
                "5|DISPATCH|Y|CPU dispatches Y: " + sjf + " (burst 2); tie on burst broken by earlier arrival.",
                "7|DISPATCH|Z|CPU dispatches Z: " + sjf + " (burst 2)."),
                dispatchRows(run(Fixtures.f04(), AlgorithmType.SJF)), "F-04 SJF dispatches");
    }

    private static void f11() {
        SimulationResult r = run(Fixtures.f11(), AlgorithmType.SJF);
        expect(r, "F-11 SJF", "P1[0,2) P3[2,3) P2[3,8)", "P1 0 2 0 2 2 0 0", "P2 1 5 3 8 7 2 2", "P3 2 1 2 3 1 0 0");
        totals(r, "F-11 SJF", 10, 2, 2);
        Check.isFalse("P1[0,2) P2[2,7) P3[7,8)".equals(trace(r.slices())), "not the rule-sensitivity trace");
        Check.isTrue(eventRows(r).stream().anyMatch(row -> row.contains("|2|DISPATCH|P3|")), "P3 is dispatched at t=2");
    }
}
