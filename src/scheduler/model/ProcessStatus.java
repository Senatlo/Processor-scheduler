package scheduler.model;

import java.util.Objects;

/**
 * The state and remaining burst of one process at a clock time (DES-02 §2.2). {@code remaining} is 0 exactly when
 * the process is completed; {@code SnapshotCalculator} guarantees that it never exceeds the process's burst.
 */
public record ProcessStatus(String processId, ProcessState state, int remaining) {

    public ProcessStatus {
        Objects.requireNonNull(processId, "processId");
        Objects.requireNonNull(state, "state");
        if (!Limits.isValidId(processId)) {
            throw new IllegalArgumentException("Invalid process ID: " + processId);
        }
        if (remaining < 0 || remaining > Limits.MAX_BURST) {
            throw new IllegalArgumentException("remaining out of range: " + remaining);
        }
        if ((state == ProcessState.COMPLETED) != (remaining == 0)) {
            throw new IllegalArgumentException("remaining is 0 exactly for a completed process");
        }
    }
}
