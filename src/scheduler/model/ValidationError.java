package scheduler.model;

import java.util.Objects;
import java.util.Set;

/**
 * One rejected input: the field, the file line (0 when the input did not come from a file) and the complete
 * user-facing message from DES-04 §7 (DES-02 §2.2).
 */
public record ValidationError(String field, int line, String message) {

    public static final String FIELD_PROCESS_ID = "process_id";
    public static final String FIELD_ARRIVAL = "arrival_time";
    public static final String FIELD_BURST = "burst_time";
    public static final String FIELD_QUANTUM = "quantum";
    public static final String FIELD_NAME = "name";
    public static final String FIELD_PROCESSES = "processes";

    private static final Set<String> FIELDS = Set.of(FIELD_PROCESS_ID, FIELD_ARRIVAL, FIELD_BURST, FIELD_QUANTUM,
            FIELD_NAME, FIELD_PROCESSES);

    public ValidationError {
        Objects.requireNonNull(field, "field");
        Objects.requireNonNull(message, "message");
        if (!FIELDS.contains(field)) {
            throw new IllegalArgumentException("Unknown field: " + field);
        }
        if (line < 0) {
            throw new IllegalArgumentException("line must be >= 0");
        }
        if (message.isBlank()) {
            throw new IllegalArgumentException("A validation error needs a message");
        }
    }
}
