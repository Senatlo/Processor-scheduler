package scheduler.testing;

import java.util.List;
import java.util.Map;
import java.util.Objects;

/** Assertions for the self-contained runner. Every failure throws an {@link AssertionError} with a message. */
public final class Check {

    /** Code expected to throw. */
    @FunctionalInterface
    public interface Action {
        void run() throws Exception;
    }

    private Check() {
    }

    public static void equal(Object expected, Object actual, String what) {
        if (!Objects.equals(expected, actual)) {
            throw new AssertionError(what + ": expected <" + expected + "> but was <" + actual + ">");
        }
    }

    public static void isTrue(boolean condition, String what) {
        if (!condition) {
            throw new AssertionError(what);
        }
    }

    public static void isFalse(boolean condition, String what) {
        if (condition) {
            throw new AssertionError(what);
        }
    }

    public static void same(Object expected, Object actual, String what) {
        if (expected != actual) {
            throw new AssertionError(what + ": expected the same instance");
        }
    }

    /** Runs {@code action} and returns the exception it throws, which must be an instance of {@code type}. */
    public static <T extends Throwable> T throwsType(Class<T> type, Action action, String what) {
        try {
            action.run();
        } catch (Throwable thrown) {
            if (type.isInstance(thrown)) {
                return type.cast(thrown);
            }
            throw new AssertionError(what + ": expected " + type.getSimpleName() + " but got " + thrown, thrown);
        }
        throw new AssertionError(what + ": expected " + type.getSimpleName() + " but nothing was thrown");
    }

    /** The list must reject modification. */
    public static void unmodifiable(List<?> list, String what) {
        try {
            list.clear();
        } catch (UnsupportedOperationException expected) {
            return;
        }
        throw new AssertionError(what + ": the list can be modified");
    }

    /** The map must reject modification. */
    public static void unmodifiable(Map<?, ?> map, String what) {
        try {
            map.clear();
        } catch (UnsupportedOperationException expected) {
            return;
        }
        throw new AssertionError(what + ": the map can be modified");
    }
}
