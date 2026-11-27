package scheduler.model;

import java.util.Objects;

/**
 * The integer metrics of one process (DES-03 §5.1). The constructor checks the formulas T = C − A, W = T − B and
 * R = S − A, and that 0 ≤ R ≤ W (DES-02 §2.2).
 */
public record ProcessMetrics(String processId, int arrivalTime, int burstTime, int firstStartTime,
                             int completionTime, int turnaroundTime, int waitingTime, int responseTime) {

    public ProcessMetrics {
        Objects.requireNonNull(processId, "processId");
        if (!Limits.isValidId(processId)) {
            throw new IllegalArgumentException("Invalid process ID: " + processId);
        }
        if (!Limits.isValidArrival(arrivalTime) || !Limits.isValidBurst(burstTime)) {
            throw new IllegalArgumentException("Arrival or burst out of range for " + processId);
        }
        if (turnaroundTime != completionTime - arrivalTime) {
            throw new IllegalArgumentException("Turnaround must equal completion - arrival for " + processId);
        }
        if (waitingTime != turnaroundTime - burstTime) {
            throw new IllegalArgumentException("Waiting must equal turnaround - burst for " + processId);
        }
        if (responseTime != firstStartTime - arrivalTime) {
            throw new IllegalArgumentException("Response must equal first start - arrival for " + processId);
        }
        if (responseTime < 0 || responseTime > waitingTime) {
            throw new IllegalArgumentException("Need 0 <= response <= waiting for " + processId);
        }
    }
}
