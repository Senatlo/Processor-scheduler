package scheduler.model;

import java.util.List;

import scheduler.engine.Fixtures;
import scheduler.engine.SchedulerEngine;
import scheduler.model.ExampleWorkloads.Example;
import scheduler.testing.Check;
import scheduler.testing.TestSuite;

/** TC-EX-01 part 1 (QA-02 §5.6): the built-in examples. Parts 2 (simulation) and 3 (files) are later phases. */
public final class ExampleWorkloadsTest implements TestSuite {

    @Override
    public String name() {
        return "ExampleWorkloadsTest";
    }

    @Override
    public List<Test> tests() {
        return List.of(
                new Test("TC-EX-01 (part 1) seven built-in examples EX-1..EX-7 with the DES-04 section 9 names",
                        ExampleWorkloadsTest::catalogue),
                new Test("TC-EX-01 (part 1) EX-1..EX-5 equal fixtures F-01, F-07, F-09, F-03 and F-10",
                        ExampleWorkloadsTest::fixtures),
                new Test("TC-EX-01 (part 1) EX-6 has 100 processes, q=4 and the hand-calculated rows 1, 2 and 100",
                        ExampleWorkloadsTest::largeWorkload),
                new Test("UNIT examples: the example list cannot be modified", ExampleWorkloadsTest::unmodifiable),
                new Test("TC-EX-01 (part 2) every built-in example simulates under every algorithm",
                        ExampleWorkloadsTest::simulates));
    }

    private static void simulates() {
        SchedulerEngine engine = new SchedulerEngine();
        for (Example example : ExampleWorkloads.all()) {
            for (AlgorithmType type : AlgorithmType.values()) {
                SimulationResult r = engine.simulate(example.scenario(), type);
                Check.equal(example.scenario().processes().size(), r.processMetrics().size(),
                        example.id() + " " + type + " has metrics for every process");
            }
        }
    }

    private static void catalogue() {
        List<Example> all = ExampleWorkloads.all();
        Check.equal(List.of("EX-1", "EX-2", "EX-3", "EX-4", "EX-5", "EX-6", "EX-7"),
                all.stream().map(Example::id).toList(), "example IDs");
        Check.equal(List.of("Textbook example", "Convoy effect", "CPU idle gaps", "Tie-breaking",
                        "Round Robin classroom", "Large workload", "Increment a memory value"),
                all.stream().map(Example::name).toList(), "example names");
        for (Example example : all) {
            Check.equal(example.name(), example.scenario().name(), example.id() + " scenario name");
        }
    }

    private static void fixtures() {
        List<Example> all = ExampleWorkloads.all();
        expectSame(all.get(0), Fixtures.f01(2));
        expectSame(all.get(1), Fixtures.f07());
        expectSame(all.get(2), Fixtures.f09());
        expectSame(all.get(3), Fixtures.f03());
        expectSame(all.get(4), Fixtures.f10());
        Check.equal(List.of(new ProcessSpec("P1", 0, 3)), all.get(6).scenario().processes(), "EX-7 workload");
        Check.equal(2, all.get(6).scenario().quantum(), "EX-7 quantum");
    }

    private static void largeWorkload() {
        Scenario ex6 = ExampleWorkloads.all().get(5).scenario();
        Check.equal(100, ex6.processes().size(), "EX-6 process count");
        Check.equal(4, ex6.quantum(), "EX-6 quantum");
        Check.equal(new ProcessSpec("P001", 0, 1), ex6.processes().get(0), "EX-6 row 1");
        Check.equal(new ProcessSpec("P002", 7, 14), ex6.processes().get(1), "EX-6 row 2");
        Check.equal(new ProcessSpec("P100", 93, 28), ex6.processes().get(99), "EX-6 row 100");
    }

    private static void unmodifiable() {
        Check.unmodifiable(ExampleWorkloads.all(), "ExampleWorkloads.all()");
    }

    private static void expectSame(Example example, Scenario fixture) {
        Check.equal(fixture.processes(), example.scenario().processes(), example.id() + " processes");
        Check.equal(fixture.quantum(), example.scenario().quantum(), example.id() + " quantum");
    }
}
