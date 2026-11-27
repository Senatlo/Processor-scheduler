package scheduler.engine;

import java.util.List;
import java.util.Objects;

/**
 * Thrown when a produced trace violates an invariant of DES-03 §9, which means a defect in the engine. It is a
 * separate type so that the GUI shows the DES-04 §11 defect message (DES-02 §3.3).
 */
public final class TraceInvariantException extends RuntimeException {

    private final List<String> violations;

    public TraceInvariantException(List<String> violations) {
        super(describe(violations));
        this.violations = List.copyOf(violations);
    }

    /** One description per violated invariant; the list is unmodifiable. */
    public List<String> violations() {
        return violations;
    }

    private static String describe(List<String> violations) {
        Objects.requireNonNull(violations, "violations");
        if (violations.isEmpty()) {
            throw new IllegalArgumentException("A trace invariant exception needs at least one violation");
        }
        return "Trace invariant violated: " + String.join("; ", violations);
    }
}
