package scheduler.testing;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

/** TC-RUN-01: the runner reports failures and maps the outcome to the ADR-007 exit codes, without exiting. */
public final class RunnerSelfTest implements TestSuite {

    @Override
    public String name() {
        return "RunnerSelfTest";
    }

    @Override
    public List<Test> tests() {
        return List.of(
                new Test("TC-RUN-01 a failing test is reported and maps to exit code 1",
                        RunnerSelfTest::failingRegistry),
                new Test("TC-RUN-01 an all-passing registry maps to exit code 0", RunnerSelfTest::passingRegistry),
                new Test("UNIT runner: an unexpected exception counts as a failure and is printed",
                        RunnerSelfTest::unexpectedException),
                new Test("UNIT runner: a filter that matches no test is a runner error (exit code 2)",
                        RunnerSelfTest::unmatchedFilter),
                new Test("UNIT runner: a suite whose test list throws an Error is a runner error (exit code 2)",
                        RunnerSelfTest::brokenSuite),
                new Test("UNIT runner: two tests with the same name are a runner error (exit code 2)",
                        RunnerSelfTest::duplicateNames),
                new Test("TC-RUN-01 main's mapping: execute returns 0 for all passing and 1 for a failure",
                        RunnerSelfTest::executeMapsSummary),
                new Test("UNIT runner: a broken registry or a second argument is a runner error (exit code 2)",
                        RunnerSelfTest::executeRunnerErrors));
    }

    private static void executeMapsSummary() {
        PrintStream quiet = new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8);
        TestSuite passing = suite(new Test("ok", () -> { }));
        TestSuite failing = suite(new Test("bad", () -> Check.isTrue(false, "deliberate")));
        Check.equal(TestRunner.EXIT_PASSED, TestRunner.execute(new String[0], () -> List.of(passing), quiet),
                "all passing");
        Check.equal(TestRunner.EXIT_FAILED, TestRunner.execute(new String[0], () -> List.of(failing), quiet),
                "one failing");
    }

    private static void executeRunnerErrors() {
        PrintStream quiet = new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8);
        Check.equal(TestRunner.EXIT_RUNNER_ERROR, TestRunner.execute(new String[0], () -> {
            throw new ExceptionInInitializerError("broken registry for DEF-01");
        }, quiet), "a registry that cannot be created");
        Check.equal(TestRunner.EXIT_RUNNER_ERROR,
                TestRunner.execute(new String[] {"a", "b"}, () -> List.of(suite(new Test("ok", () -> { }))), quiet),
                "two command-line arguments");
    }

    private static void brokenSuite() {
        TestSuite broken = new TestSuite() {
            @Override
            public String name() {
                return "broken";
            }

            @Override
            public List<Test> tests() {
                throw new ExceptionInInitializerError("broken suite for DEF-01");
            }
        };
        Captured run = runCaptured(List.of(broken), "");
        Check.equal(TestRunner.EXIT_RUNNER_ERROR, run.summary().exitCode(), "exit code");
        Check.isTrue(run.output().contains("RUNNER ERROR") && run.output().contains("broken suite for DEF-01"),
                "the runner error names the cause");
    }

    private static void duplicateNames() {
        TestSuite inner = suite(new Test("TC-X-01 same", () -> { }), new Test("TC-X-01 same", () -> { }));
        Captured run = runCaptured(List.of(inner), "");
        Check.equal(TestRunner.EXIT_RUNNER_ERROR, run.summary().exitCode(), "exit code");
        Check.isTrue(run.output().contains("TC-X-01 same"), "the duplicated name is printed");
    }

    private static void failingRegistry() {
        TestSuite inner = suite(new Test("passes", () -> { }),
                new Test("fails", () -> Check.isTrue(false, "deliberate failure for TC-RUN-01")));
        Captured run = runCaptured(List.of(inner), "");
        Check.equal(1, run.summary().passed(), "passed count");
        Check.equal(1, run.summary().failed(), "failed count");
        Check.equal(TestRunner.EXIT_FAILED, run.summary().exitCode(), "exit code");
        Check.isTrue(run.output().contains("FAIL  fails"), "the failing test is marked FAIL");
        Check.isTrue(run.output().contains("deliberate failure for TC-RUN-01"), "the failure message is printed");
        Check.isTrue(run.output().contains("Summary: 2 tests, 1 passed, 1 failed"), "the summary line");
    }

    private static void passingRegistry() {
        TestSuite inner = suite(new Test("first", () -> { }), new Test("second", () -> Check.isTrue(true, "true")));
        Captured run = runCaptured(List.of(inner), "");
        Check.equal(2, run.summary().passed(), "passed count");
        Check.equal(0, run.summary().failed(), "failed count");
        Check.equal(TestRunner.EXIT_PASSED, run.summary().exitCode(), "exit code");
        Check.isTrue(run.output().contains("Summary: 2 tests, 2 passed, 0 failed"), "the summary line");
    }

    private static void unexpectedException() {
        TestSuite inner = suite(new Test("explodes", () -> {
            throw new IllegalStateException("boom");
        }));
        Captured run = runCaptured(List.of(inner), "");
        Check.equal(1, run.summary().failed(), "failed count");
        Check.equal(TestRunner.EXIT_FAILED, run.summary().exitCode(), "exit code");
        Check.isTrue(run.output().contains("unexpected java.lang.IllegalStateException: boom"),
                "the unexpected exception is printed");
    }

    private static void unmatchedFilter() {
        TestSuite inner = suite(new Test("TC-X-01 something", () -> { }));
        Captured run = runCaptured(List.of(inner), "TC-NONE");
        Check.equal(TestRunner.EXIT_RUNNER_ERROR, run.summary().exitCode(), "exit code");
        Check.isTrue(run.output().contains("RUNNER ERROR"), "the runner error is printed");
    }

    private record Captured(TestRunner.Summary summary, String output) {
    }

    private static Captured runCaptured(List<TestSuite> suites, String prefix) {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        PrintStream out = new PrintStream(buffer, true, StandardCharsets.UTF_8);
        TestRunner.Summary summary = TestRunner.run(suites, prefix, out);
        return new Captured(summary, buffer.toString(StandardCharsets.UTF_8));
    }

    private static TestSuite suite(Test... tests) {
        List<Test> list = List.of(tests);
        return new TestSuite() {
            @Override
            public String name() {
                return "inner";
            }

            @Override
            public List<Test> tests() {
                return list;
            }
        };
    }
}
