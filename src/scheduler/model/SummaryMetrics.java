package scheduler.model;

/**
 * Summary metrics over the observation window {@code [0, Cmax]} (DES-03 §5.2). Totals are exact {@code long}
 * values; the {@code double} values must equal the formulas evaluated from them, which {@link #of} guarantees.
 */
public record SummaryMetrics(int processCount, int makespan, int busyTime, int idleTime, int dispatchCount,
                             long totalTurnaround, long totalWaiting, long totalResponse,
                             double averageTurnaround, double averageWaiting, double averageResponse,
                             double cpuUtilizationPercent, double throughput) {

    public SummaryMetrics {
        if (processCount < 1 || processCount > Limits.MAX_PROCESSES) {
            throw new IllegalArgumentException("processCount must be 1-100, got " + processCount);
        }
        if (busyTime < 1 || busyTime > makespan) {
            throw new IllegalArgumentException("Need 1 <= busyTime <= makespan");
        }
        if (idleTime != makespan - busyTime) {
            throw new IllegalArgumentException("idleTime must equal makespan - busyTime");
        }
        if (dispatchCount < processCount) {
            throw new IllegalArgumentException("Every process is dispatched at least once");
        }
        if (totalResponse < 0 || totalResponse > totalWaiting || totalWaiting > totalTurnaround) {
            throw new IllegalArgumentException("Need 0 <= totalResponse <= totalWaiting <= totalTurnaround");
        }
        requireDerived(averageTurnaround, (double) totalTurnaround / processCount, "averageTurnaround");
        requireDerived(averageWaiting, (double) totalWaiting / processCount, "averageWaiting");
        requireDerived(averageResponse, (double) totalResponse / processCount, "averageResponse");
        requireDerived(cpuUtilizationPercent, 100.0 * busyTime / makespan, "cpuUtilizationPercent");
        requireDerived(throughput, (double) processCount / makespan, "throughput");
    }

    /** Builds the summary from the exact values and derives idle time, averages, utilisation and throughput. */
    public static SummaryMetrics of(int processCount, int makespan, int busyTime, int dispatchCount,
                                    long totalTurnaround, long totalWaiting, long totalResponse) {
        if (processCount < 1 || makespan < 1) {
            throw new IllegalArgumentException("processCount and makespan must be >= 1");
        }
        return new SummaryMetrics(processCount, makespan, busyTime, makespan - busyTime, dispatchCount,
                totalTurnaround, totalWaiting, totalResponse,
                (double) totalTurnaround / processCount, (double) totalWaiting / processCount,
                (double) totalResponse / processCount, 100.0 * busyTime / makespan,
                (double) processCount / makespan);
    }

    private static void requireDerived(double actual, double expected, String name) {
        if (Double.compare(actual, expected) != 0) {
            throw new IllegalArgumentException(name + " must equal its DES-03 §5.2 formula");
        }
    }
}
