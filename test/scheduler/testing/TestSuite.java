package scheduler.testing;

import java.util.List;
import java.util.Objects;

/** A named group of tests, registered explicitly in {@link TestRunner} without reflection (ADR-007). */
public interface TestSuite {

    /** The body of one test. It fails by throwing, normally an {@link AssertionError} from {@link Check}. */
    @FunctionalInterface
    interface Body {
        void run() throws Exception;
    }

    /** One named test. Names start with the QA-02 test case ID, or with "UNIT" for supporting checks. */
    record Test(String name, Body body) {

        public Test {
            Objects.requireNonNull(body, "body");
            if (name == null || name.isBlank()) {
                throw new IllegalArgumentException("A test needs a name");
            }
        }
    }

    /** The suite name shown in runner errors. */
    String name();

    /** The tests of this suite, in the order they run. */
    List<Test> tests();
}
