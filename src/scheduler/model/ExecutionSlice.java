package scheduler.model;

import java.util.Objects;

/**
 * A half-open interval {@code [start, end)} during which the CPU runs one process or is idle (DES-02 §2.2).
 */
public record ExecutionSlice(SliceKind kind, String processId, int start, int end) {

    public ExecutionSlice {
        Objects.requireNonNull(kind, "kind");
        if (start < 0 || start >= end) {
            throw new IllegalArgumentException("A slice needs 0 <= start < end, got [" + start + "," + end + ")");
        }
        if ((processId != null) != (kind == SliceKind.PROCESS)) {
            throw new IllegalArgumentException("processId must be set exactly for PROCESS slices");
        }
        if (processId != null && !Limits.isValidId(processId)) {
            throw new IllegalArgumentException("Invalid process ID: " + processId);
        }
    }

    /** A slice in which {@code processId} runs. */
    public static ExecutionSlice process(String processId, int start, int end) {
        return new ExecutionSlice(SliceKind.PROCESS, Objects.requireNonNull(processId, "processId"), start, end);
    }

    /** A slice in which the CPU is idle. */
    public static ExecutionSlice idle(int start, int end) {
        return new ExecutionSlice(SliceKind.IDLE, null, start, end);
    }

    public int length() {
        return end - start;
    }
}
