package scheduler.model;

/** Whether an execution slice runs a process or leaves the CPU idle (DES-02 §2.2). */
public enum SliceKind {
    PROCESS,
    IDLE
}
