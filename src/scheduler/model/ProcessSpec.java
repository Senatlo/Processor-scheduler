package scheduler.model;

import java.util.Objects;

/**
 * One simulated process as entered by the user: an ID, an arrival time and a CPU burst time (DES-02 §2.2).
 * The constructor enforces the {@link Limits} rules, so an invalid process can never exist.
 */
public record ProcessSpec(String id, int arrivalTime, int burstTime, ArithmeticLesson arithmetic) {

    public ProcessSpec(String id, int arrivalTime, int burstTime) {
        this(id, arrivalTime, burstTime, null);
    }

    public ProcessSpec {
        Objects.requireNonNull(id, "id");
        if (!Limits.isValidId(id)) {
            throw new IllegalArgumentException("Invalid process ID: " + id);
        }
        if (!Limits.isValidArrival(arrivalTime)) {
            throw new IllegalArgumentException("Arrival time out of range for " + id + ": " + arrivalTime);
        }
        if (!Limits.isValidBurst(burstTime)) {
            throw new IllegalArgumentException("Burst time out of range for " + id + ": " + burstTime);
        }
        if (arithmetic != null && burstTime != ArithmeticLesson.BURST) {
            throw new IllegalArgumentException("An arithmetic lesson uses exactly 3 CPU units.");
        }
    }
}
