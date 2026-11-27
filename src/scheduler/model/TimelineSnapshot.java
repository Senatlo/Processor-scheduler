package scheduler.model;

import java.util.List;
import java.util.Objects;

/**
 * What the GUI shows at clock {@code time}, derived from a result and never stored (DES-03 §10). Exactly one of
 * "a process is running", {@code idle} and {@code finished} holds, and {@code finished} holds exactly at Cmax.
 */
public record TimelineSnapshot(int time, int makespan, String runningProcessId, boolean idle, boolean finished,
                               List<ProcessStatus> processes, List<String> readyQueue, int visibleEventCount) {

    public TimelineSnapshot {
        if (makespan < 1 || time < 0 || time > makespan) {
            throw new IllegalArgumentException("Need makespan >= 1 and 0 <= time <= makespan");
        }
        int cpuStates = (runningProcessId != null ? 1 : 0) + (idle ? 1 : 0) + (finished ? 1 : 0);
        if (cpuStates != 1) {
            throw new IllegalArgumentException("Exactly one of running, idle and finished must hold");
        }
        if (finished != (time == makespan)) {
            throw new IllegalArgumentException("finished holds exactly when time == makespan");
        }
        if (runningProcessId != null && !Limits.isValidId(runningProcessId)) {
            throw new IllegalArgumentException("Invalid running process ID: " + runningProcessId);
        }
        processes = List.copyOf(Objects.requireNonNull(processes, "processes"));
        readyQueue = List.copyOf(Objects.requireNonNull(readyQueue, "readyQueue"));
        if (visibleEventCount < 0) {
            throw new IllegalArgumentException("visibleEventCount must be >= 0");
        }
    }
}
