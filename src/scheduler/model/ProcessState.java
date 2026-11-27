package scheduler.model;

/** The state of a simulated process at a clock time (DES-03 §10.1); separate from the playback state. */
public enum ProcessState {
    NOT_ARRIVED("Not Arrived"),
    READY("Ready"),
    RUNNING("Running"),
    COMPLETED("Completed");

    private final String label;

    ProcessState(String label) {
        this.label = label;
    }

    /** The text shown in the process-states table. */
    public String label() {
        return label;
    }
}
