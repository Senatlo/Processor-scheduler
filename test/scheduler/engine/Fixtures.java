package scheduler.engine;

import java.util.ArrayList;
import java.util.List;

import scheduler.model.ProcessSpec;
import scheduler.model.Scenario;

/** The QA-02 §3 fixture inputs F-01…F-11 and W-MAX, typed as literals from the fixture catalogue. */
public final class Fixtures {

    private Fixtures() {
    }

    /** F-01, the baseline from the brief; QA-02 uses q = 2, 1 and 10. */
    public static Scenario f01(int quantum) {
        return scenario("F-01", quantum, p("P1", 0, 6), p("P2", 1, 3), p("P3", 2, 1));
    }

    public static Scenario f02() {
        return scenario("F-02", 2, p("P1", 2, 3), p("P2", 8, 2));
    }

    public static Scenario f03() {
        return scenario("F-03", 2, p("A", 0, 4), p("B", 0, 4), p("C", 0, 2));
    }

    public static Scenario f04() {
        return scenario("F-04", 2, p("X", 0, 5), p("Z", 2, 2), p("Y", 1, 2));
    }

    public static Scenario f05() {
        return scenario("F-05", 2, p("P1", 3, 5));
    }

    public static Scenario f06() {
        return scenario("F-06", 2, p("P1", 0, 4), p("P2", 2, 1));
    }

    public static Scenario f07() {
        return scenario("F-07", 2, p("L", 0, 8), p("A", 0, 1), p("B", 0, 1), p("C", 0, 1));
    }

    public static Scenario f08() {
        return scenario("F-08", 2, p("P1", 0, 2), p("P2", 2, 2));
    }

    public static Scenario f09() {
        return scenario("F-09", 2, p("P1", 2, 3), p("P2", 4, 2), p("P3", 12, 4));
    }

    public static Scenario f10() {
        return scenario("F-10", 3, p("P1", 0, 5), p("P2", 1, 3), p("P3", 2, 8), p("P4", 3, 6), p("P5", 4, 2));
    }

    public static Scenario f11() {
        return scenario("F-11", 2, p("P1", 0, 2), p("P2", 1, 5), p("P3", 2, 1));
    }

    /** W-MAX: P1…P100, where Pk has arrival ((k−1)·97) mod 10001 and burst 1000; q = 10 (QA-02 §3). */
    public static Scenario wMax() {
        List<ProcessSpec> processes = new ArrayList<>();
        for (int k = 1; k <= 100; k++) {
            processes.add(p("P" + k, ((k - 1) * 97) % 10001, 1000));
        }
        return new Scenario("W-MAX", processes, 10);
    }

    private static Scenario scenario(String name, int quantum, ProcessSpec... processes) {
        return new Scenario(name, List.of(processes), quantum);
    }

    private static ProcessSpec p(String id, int arrival, int burst) {
        return new ProcessSpec(id, arrival, burst);
    }
}
