package scheduler.engine;

import java.util.List;

import scheduler.model.ProcessSpec;
import scheduler.model.Scenario;
import scheduler.testing.Check;
import scheduler.testing.TestSuite;

/** QA-02 §5.7: every fixture input builds a valid scenario with the catalogued processes and quantum. */
public final class FixturesTest implements TestSuite {

    @Override
    public String name() {
        return "FixturesTest";
    }

    @Override
    public List<Test> tests() {
        return List.of(
                new Test("UNIT fixtures: F-01..F-11 build valid scenarios with the QA-02 section 3 sizes and quanta",
                        FixturesTest::catalogue),
                new Test("UNIT fixtures: W-MAX has 100 processes, q=10 and the hand-calculated rows",
                        FixturesTest::wMax));
    }

    private static void catalogue() {
        // Each row is typed again from QA-02 section 3, so a typing error in Fixtures is caught.
        expect(Fixtures.f01(2), 2, p("P1", 0, 6), p("P2", 1, 3), p("P3", 2, 1));
        expect(Fixtures.f01(1), 1, p("P1", 0, 6), p("P2", 1, 3), p("P3", 2, 1));
        expect(Fixtures.f01(10), 10, p("P1", 0, 6), p("P2", 1, 3), p("P3", 2, 1));
        expect(Fixtures.f02(), 2, p("P1", 2, 3), p("P2", 8, 2));
        expect(Fixtures.f03(), 2, p("A", 0, 4), p("B", 0, 4), p("C", 0, 2));
        expect(Fixtures.f04(), 2, p("X", 0, 5), p("Z", 2, 2), p("Y", 1, 2));
        expect(Fixtures.f05(), 2, p("P1", 3, 5));
        expect(Fixtures.f06(), 2, p("P1", 0, 4), p("P2", 2, 1));
        expect(Fixtures.f07(), 2, p("L", 0, 8), p("A", 0, 1), p("B", 0, 1), p("C", 0, 1));
        expect(Fixtures.f08(), 2, p("P1", 0, 2), p("P2", 2, 2));
        expect(Fixtures.f09(), 2, p("P1", 2, 3), p("P2", 4, 2), p("P3", 12, 4));
        expect(Fixtures.f10(), 3, p("P1", 0, 5), p("P2", 1, 3), p("P3", 2, 8), p("P4", 3, 6), p("P5", 4, 2));
        expect(Fixtures.f11(), 2, p("P1", 0, 2), p("P2", 1, 5), p("P3", 2, 1));
    }

    private static void wMax() {
        Scenario w = Fixtures.wMax();
        Check.equal(100, w.processes().size(), "W-MAX process count");
        Check.equal(10, w.quantum(), "W-MAX quantum");
        Check.equal(new ProcessSpec("P1", 0, 1000), w.processes().get(0), "W-MAX row 1");
        Check.equal(new ProcessSpec("P2", 97, 1000), w.processes().get(1), "W-MAX row 2");
        Check.equal(new ProcessSpec("P100", 9603, 1000), w.processes().get(99), "W-MAX row 100");
        Check.isTrue(w.processes().stream().allMatch(p -> p.burstTime() == 1000), "every W-MAX burst is 1000");
    }

    private static void expect(Scenario scenario, int quantum, ProcessSpec... processes) {
        Check.equal(List.of(processes), scenario.processes(), scenario.name() + " processes in input order");
        Check.equal(quantum, scenario.quantum(), scenario.name() + " quantum");
    }

    private static ProcessSpec p(String id, int arrival, int burst) {
        return new ProcessSpec(id, arrival, burst);
    }
}
