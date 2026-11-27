package scheduler.model;

import java.util.Objects;

/**
 * One explained scheduling event at a time instant (DES-02 §2.2). {@code processId} is null exactly for
 * {@link EventType#CPU_IDLE} and {@link EventType#SIMULATION_END}.
 */
public record SimulationEvent(int sequence, int time, EventType type, String processId, String message) {

    public SimulationEvent {
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(message, "message");
        if (sequence < 0 || time < 0) {
            throw new IllegalArgumentException("sequence and time must be >= 0");
        }
        boolean withoutProcess = type == EventType.CPU_IDLE || type == EventType.SIMULATION_END;
        if ((processId == null) != withoutProcess) {
            throw new IllegalArgumentException("processId must be null exactly for CPU_IDLE and SIMULATION_END");
        }
        if (processId != null && !Limits.isValidId(processId)) {
            throw new IllegalArgumentException("Invalid process ID: " + processId);
        }
        if (message.isBlank()) {
            throw new IllegalArgumentException("An event needs a message");
        }
    }
}
