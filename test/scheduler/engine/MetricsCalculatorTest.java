package scheduler.engine;

import java.util.List;

import scheduler.model.ExecutionSlice;
import scheduler.model.ProcessMetrics;
import scheduler.model.Scenario;
import scheduler.model.SliceKind;
import scheduler.model.SummaryMetrics;
import scheduler.testing.Check;
import scheduler.testing.TestSuite;

/** TC-MET-01 (DEL-05 B2): the calculator is fed literal QA-02 slice lists, independent of the schedulers. */
public final class MetricsCalculatorTest implements TestSuite {

    @Override
    public String name() {
        return "MetricsCalculatorTest";
    }

    @Override
    public List<Test> tests() {
        return List.of(new Test("TC-MET-01 F-02, F-09, F-05 literal slices: busy, idle, utilisation, throughput; "
                + "idle slices sum to the idle time", MetricsCalculatorTest::summaries));
    }

    private static void summaries() {
        expect(Fixtures.f02(), List.of(ExecutionSlice.idle(0, 2), ExecutionSlice.process("P1", 2, 5),
                ExecutionSlice.idle(5, 8), ExecutionSlice.process("P2", 8, 10)), 10, 5, 5, 50.0, 0.2);
        expect(Fixtures.f09(), List.of(ExecutionSlice.idle(0, 2), ExecutionSlice.process("P1", 2, 5),
                ExecutionSlice.process("P2", 5, 7), ExecutionSlice.idle(7, 12), ExecutionSlice.process("P3", 12, 16)),
                16, 9, 7, 56.25, 0.1875);
        expect(Fixtures.f05(), List.of(ExecutionSlice.idle(0, 3), ExecutionSlice.process("P1", 3, 8)),
                8, 5, 3, 62.5, 0.125);
    }

    private static void expect(Scenario scenario, List<ExecutionSlice> slices, int makespan, int busy, int idle,
                               double utilisation, double throughput) {
        List<ProcessMetrics> metrics = MetricsCalculator.perProcess(scenario, slices);
        long processSlices = slices.stream().filter(s -> s.kind() == SliceKind.PROCESS).count();
        SummaryMetrics summary = MetricsCalculator.summary(metrics, (int) processSlices);
        String what = scenario.name();
        Check.equal(makespan, summary.makespan(), what + " Cmax");
        Check.equal(busy, summary.busyTime(), what + " busy time");
        Check.equal(idle, summary.idleTime(), what + " idle time");
        Check.equal(utilisation, summary.cpuUtilizationPercent(), what + " utilisation");
        Check.equal(throughput, summary.throughput(), what + " throughput");
        int idleSlices = slices.stream().filter(s -> s.kind() == SliceKind.IDLE).mapToInt(ExecutionSlice::length).sum();
        Check.equal(idle, idleSlices, what + " sum of idle slice lengths equals the idle time");
    }
}
