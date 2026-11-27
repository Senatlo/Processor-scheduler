package scheduler.engine;

import static scheduler.engine.EngineTestSupport.ENGINE;

import java.util.List;

import scheduler.model.AlgorithmType;
import scheduler.model.ComparisonResult;
import scheduler.model.Scenario;
import scheduler.model.SimulationResult;
import scheduler.model.ValidationError;
import scheduler.testing.Check;
import scheduler.testing.TestSuite;

/** Comparison cases of QA-02 §5.4 (DEL-05 B8): TC-CMP-01…03 and TC-ENG-22 (compare). */
public final class ComparisonServiceTest implements TestSuite {

    private static final ComparisonService SERVICE = new ComparisonService(ENGINE);

    @Override
    public String name() {
        return "ComparisonServiceTest";
    }

    @Override
    public List<Test> tests() {
        return List.of(
                new Test("TC-CMP-01 compare(F-01): three results share the input scenario, which is unchanged",
                        ComparisonServiceTest::sameInput),
                new Test("TC-CMP-02 F-01 q=2: totals, dispatches, lowest averages [SJF, RR], P2 waiting 5/6/4",
                        ComparisonServiceTest::f01),
                new Test("TC-CMP-03 F-07 q=2: totals; lowest waiting and turnaround [SJF]", ComparisonServiceTest::f07),
                new Test("TC-ENG-22 compare(empty scenario): rejected with V-EMPTY-RUN",
                        ComparisonServiceTest::emptyScenario));
    }

    private static void sameInput() {
        Scenario input = Fixtures.f01(2);
        ComparisonResult c = SERVICE.compare(input);
        Check.equal(List.of(AlgorithmType.FCFS, AlgorithmType.SJF, AlgorithmType.RR), List.copyOf(c.results().keySet()),
                "three results in FCFS, SJF, RR order");
        for (SimulationResult r : c.results().values()) {
            Check.same(input, r.scenario(), r.algorithm() + " uses the input scenario instance");
        }
        Check.equal(Fixtures.f01(2), input, "the input equals a pre-built copy afterwards");
    }

    private static void f01() {
        ComparisonResult c = SERVICE.compare(Fixtures.f01(2));
        expectTotals(c, List.of(12L, 10L, 10L), List.of(22L, 20L, 20L), List.of(12L, 10L, 3L), List.of(3, 3, 6));
        Check.equal(List.of(AlgorithmType.SJF, AlgorithmType.RR), ComparisonService.lowestAverageWaiting(c),
                "lowest average waiting");
        Check.equal(List.of(AlgorithmType.SJF, AlgorithmType.RR), ComparisonService.lowestAverageTurnaround(c),
                "lowest average turnaround");
        Check.equal(List.of(5, 6, 4), c.results().values().stream().map(r -> r.processMetrics().get(1).waitingTime())
                .toList(), "P2 waiting time per algorithm");
    }

    private static void f07() {
        ComparisonResult c = SERVICE.compare(Fixtures.f07());
        expectTotals(c, List.of(27L, 6L, 12L), List.of(38L, 17L, 23L), List.of(27L, 6L, 9L), List.of(4, 4, 7));
        Check.equal(List.of(AlgorithmType.SJF), ComparisonService.lowestAverageWaiting(c), "lowest average waiting");
        Check.equal(List.of(AlgorithmType.SJF), ComparisonService.lowestAverageTurnaround(c),
                "lowest average turnaround");
    }

    private static void emptyScenario() {
        InvalidScenarioException e = Check.throwsType(InvalidScenarioException.class,
                () -> SERVICE.compare(Scenario.empty()), "compare(empty)");
        Check.equal(List.of(new ValidationError(ValidationError.FIELD_PROCESSES, 0,
                "Add at least one process before running a simulation.")), e.errors(), "V-EMPTY-RUN");
    }

    private static void expectTotals(ComparisonResult c, List<Long> waiting, List<Long> turnaround, List<Long> response,
                                     List<Integer> dispatches) {
        String what = c.scenario().name();
        Check.equal(waiting, c.results().values().stream().map(r -> r.summary().totalWaiting()).toList(),
                what + " total waiting FCFS/SJF/RR");
        Check.equal(turnaround, c.results().values().stream().map(r -> r.summary().totalTurnaround()).toList(),
                what + " total turnaround FCFS/SJF/RR");
        Check.equal(response, c.results().values().stream().map(r -> r.summary().totalResponse()).toList(),
                what + " total response FCFS/SJF/RR");
        Check.equal(dispatches, c.results().values().stream().map(r -> r.summary().dispatchCount()).toList(),
                what + " dispatches FCFS/SJF/RR");
    }
}
