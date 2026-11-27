package scheduler.model;

/** The kinds of scheduling event; their messages are catalogued in DES-03 §6.1. */
public enum EventType {
    ARRIVAL,
    DISPATCH,
    QUANTUM_EXPIRED,
    REQUEUE,
    COMPLETION,
    CPU_IDLE,
    SIMULATION_END
}
