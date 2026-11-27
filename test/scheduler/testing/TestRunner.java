package scheduler.testing;

import java.io.PrintStream;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.Supplier;

import scheduler.controller.ScenarioEditorTest;
import scheduler.controller.PlaybackControllerTest;
import scheduler.controller.AppControllerTest;
import scheduler.storage.FoundationalStorageTest;
import scheduler.storage.ResultExporterTest;
import scheduler.storage.HistoryStoreTest;
import scheduler.storage.ExampleFilesTest;
import scheduler.ui.UISupportTest;
import scheduler.ui.BackgroundTaskTest;
import scheduler.ui.ProcessFlowTest;
import scheduler.ui.CpuMemoryPanelTest;
import scheduler.engine.CpuLessonEngineTest;
import scheduler.engine.ComparisonServiceTest;
import scheduler.engine.CrossAlgorithmFixtureTest;
import scheduler.engine.DifferentialTest;
import scheduler.engine.EngineContractsTest;
import scheduler.engine.FcfsSchedulerTest;
import scheduler.engine.FixturesTest;
import scheduler.engine.MetricsCalculatorTest;
import scheduler.engine.PerformanceTest;
import scheduler.engine.PropertyTest;
import scheduler.engine.RoundRobinSchedulerTest;
import scheduler.engine.ScenarioValidatorTest;
import scheduler.engine.SchedulerEngineTest;
import scheduler.engine.SjfSchedulerTest;
import scheduler.engine.SnapshotCalculatorTest;
import scheduler.engine.TraceInvariantCheckerTest;
import scheduler.model.ExampleWorkloadsTest;
import scheduler.model.FormatsTest;
import scheduler.model.ModelRecordsTest;

/**
 * Runs the registered suites, prints PASS or FAIL for each test and a summary, and maps the outcome to an exit
 * code (ADR-007): 0 when every selected test passed, 1 when any test failed, 2 for a runner error.
 * Usage: {@code java -cp "build/classes;build/test-classes" scheduler.testing.TestRunner [name-prefix]}.
 */
public final class TestRunner {

    public static final int EXIT_PASSED = 0;
    public static final int EXIT_FAILED = 1;
    public static final int EXIT_RUNNER_ERROR = 2;

    /** One failed test and the message that explains it. */
    public record Failure(String testName, String message) {
    }

    /** The outcome of one run; {@code runnerError} is null unless the run could not start. */
    public record Summary(int passed, List<Failure> failures, String runnerError) {

        public Summary {
            failures = List.copyOf(failures);
        }

        public int failed() {
            return failures.size();
        }

        public int exitCode() {
            if (runnerError != null) {
                return EXIT_RUNNER_ERROR;
            }
            return failures.isEmpty() ? EXIT_PASSED : EXIT_FAILED;
        }
    }

    private TestRunner() {
    }

    /** Every suite of the test source. A new suite must be added here explicitly. */
    public static List<TestSuite> allSuites() {
        return List.of(
                new RunnerSelfTest(),
                new ArchitectureTest(),
                new ModelRecordsTest(),
                new FormatsTest(),
                new ScenarioValidatorTest(),
                new EngineContractsTest(),
                new FixturesTest(),
                new ScenarioEditorTest(),
                new ExampleWorkloadsTest(),
                new FcfsSchedulerTest(),
                new MetricsCalculatorTest(),
                new TraceInvariantCheckerTest(),
                new SchedulerEngineTest(),
                new SjfSchedulerTest(),
                new RoundRobinSchedulerTest(),
                new CrossAlgorithmFixtureTest(),
                new PropertyTest(),
                new DifferentialTest(),
                new ComparisonServiceTest(),
                new SnapshotCalculatorTest(),
                new PerformanceTest(),
                new PlaybackControllerTest(),
                new AppControllerTest(),
                new FoundationalStorageTest(),
                new ResultExporterTest(),
                new HistoryStoreTest(),
                new ExampleFilesTest(),
                new UISupportTest(),
                new BackgroundTaskTest(),
                new ProcessFlowTest(),
                new CpuLessonEngineTest(),
                new CpuMemoryPanelTest());
    }

    /** Runs every test whose name starts with {@code prefix} and reports to {@code out}; never exits the JVM. */
    public static Summary run(List<TestSuite> suites, String prefix, PrintStream out) {
        Objects.requireNonNull(suites, "suites");
        Objects.requireNonNull(prefix, "prefix");
        Objects.requireNonNull(out, "out");
        List<TestSuite.Test> selected = new ArrayList<>();
        Set<String> names = new HashSet<>();
        for (TestSuite suite : suites) {
            List<TestSuite.Test> tests;
            try {
                tests = suite.tests();
            } catch (Throwable e) {
                // DEF-01: any failure while building a test list, including an Error, is a runner error (ADR-007).
                return runnerError(out, "suite " + suite.name() + " could not build its tests: " + e);
            }
            for (TestSuite.Test test : tests) {
                if (!names.add(test.name())) {
                    return runnerError(out, "two tests are named '" + test.name() + "'");
                }
                if (test.name().startsWith(prefix)) {
                    selected.add(test);
                }
            }
        }
        if (selected.isEmpty()) {
            return runnerError(out, "no test name starts with '" + prefix + "'");
        }
        int passed = 0;
        List<Failure> failures = new ArrayList<>();
        for (TestSuite.Test test : selected) {
            String problem = runOne(test);
            if (problem == null) {
                passed++;
                out.println("PASS  " + test.name());
            } else {
                failures.add(new Failure(test.name(), problem));
                out.println("FAIL  " + test.name());
                out.println("      " + problem);
            }
        }
        out.println();
        out.println("Summary: " + selected.size() + " tests, " + passed + " passed, " + failures.size() + " failed");
        out.flush();
        return new Summary(passed, failures, null);
    }

    /** Runs the suites from {@code registry} for the command-line {@code args} and returns the exit code. */
    public static int execute(String[] args, Supplier<List<TestSuite>> registry, PrintStream out) {
        if (args.length > 1) {
            return runnerError(out, "usage: TestRunner [name-prefix]").exitCode();
        }
        List<TestSuite> suites;
        try {
            suites = registry.get();
        } catch (Throwable e) {
            // DEF-01: a suite constructor or static initialiser that fails is a runner error, not a crash.
            return runnerError(out, "the test registry could not be created: " + e).exitCode();
        }
        return run(suites, args.length == 1 ? args[0] : "", out).exitCode();
    }

    public static void main(String[] args) {
        System.exit(execute(args, TestRunner::allSuites, System.out));
    }

    /** Returns null when the test passes, otherwise the failure message. */
    private static String runOne(TestSuite.Test test) {
        try {
            test.body().run();
            return null;
        } catch (AssertionError failure) {
            return String.valueOf(failure.getMessage());
        } catch (Throwable unexpected) {
            StackTraceElement[] trace = unexpected.getStackTrace();
            String where = trace.length > 0 ? " at " + trace[0] : "";
            return "unexpected " + unexpected + where;
        }
    }

    private static Summary runnerError(PrintStream out, String message) {
        out.println("RUNNER ERROR: " + message);
        out.flush();
        return new Summary(0, List.of(), message);
    }
}
