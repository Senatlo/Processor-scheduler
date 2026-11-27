package scheduler.model;

/**
 * The three scheduling algorithms and their fixed label forms (DES-02 §2.3). No other class assembles these labels.
 */
public enum AlgorithmType {
    FCFS("FCFS", "First Come, First Served (FCFS)"),
    SJF("SJF", "Shortest Job First (SJF, non-preemptive)"),
    RR("RR", "Round Robin");

    private final String code;
    private final String displayName;

    AlgorithmType(String code, String displayName) {
        this.code = code;
        this.displayName = displayName;
    }

    /** The short code used in files, tables and comparison sentences. */
    public String code() {
        return code;
    }

    /** The long name used in the combo box, the Showing line and the event-log header. */
    public String displayName() {
        return displayName;
    }

    /** Tables and history rows: {@code RR (q=2)}; FCFS and SJF use their code. */
    public String tableLabel(int quantum) {
        return this == RR ? code + " (q=" + quantum + ")" : code;
    }

    /** The Showing line: {@code Round Robin (q=2)}; FCFS and SJF use their display name. */
    public String showingLabel(int quantum) {
        return this == RR ? displayName + " (q=" + quantum + ")" : displayName;
    }

    /** The event-log header: {@code Round Robin (quantum 2)}; FCFS and SJF use their display name. */
    public String eventLogLabel(int quantum) {
        return this == RR ? displayName + " (quantum " + quantum + ")" : displayName;
    }
}
