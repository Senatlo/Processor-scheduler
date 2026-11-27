package scheduler.model;

import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;

/**
 * An immutable scenario: a name, the processes in input order and the Round Robin quantum (DES-02 §2.2).
 * The list order is the input order used for tie-breaking. A scenario may be empty; running a simulation
 * needs at least one process, which the engine checks (DES-03 §8.4).
 */
public record Scenario(String name, List<ProcessSpec> processes, int quantum) {

    public Scenario {
        Objects.requireNonNull(name, "name");
        if (!Limits.isValidName(name)) {
            throw new IllegalArgumentException("Invalid scenario name: " + name);
        }
        processes = List.copyOf(Objects.requireNonNull(processes, "processes"));
        if (processes.size() > Limits.MAX_PROCESSES) {
            throw new IllegalArgumentException("Too many processes: " + processes.size());
        }
        Set<String> seen = new HashSet<>();
        for (ProcessSpec process : processes) {
            // FR-VAL-02: IDs are unique when compared case-insensitively.
            if (!seen.add(process.id().toLowerCase(Locale.ROOT))) {
                throw new IllegalArgumentException("Duplicate process ID (case-insensitive): " + process.id());
            }
        }
        if (!Limits.isValidQuantum(quantum)) {
            throw new IllegalArgumentException("Quantum out of range: " + quantum);
        }
    }

    /** The scenario used after New or Reset: name "Untitled", no processes, quantum 2. */
    public static Scenario empty() {
        return new Scenario(Limits.DEFAULT_NAME, List.of(), Limits.DEFAULT_QUANTUM);
    }
}
