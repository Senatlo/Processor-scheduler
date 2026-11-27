package scheduler.controller;

import java.util.List;
import java.util.Objects;
import scheduler.model.ComparisonResult;
import scheduler.model.Scenario;
import scheduler.model.SimulationResult;
import scheduler.storage.HistoryEntry;

/** Immutable background result for opening a saved history entry (DES-02 §4.3). */
public record ReopenedEntry(HistoryEntry entry, Scenario scenario, SimulationResult simulation,
                            ComparisonResult comparison, boolean metricsMismatch, List<String> warnings) {
    public ReopenedEntry {
        Objects.requireNonNull(entry, "entry");
        Objects.requireNonNull(scenario, "scenario");
        warnings = List.copyOf(warnings);
        if ((simulation == null) == (comparison == null)
                || (entry.kind() == HistoryEntry.Kind.SIMULATION) != (simulation != null)) {
            throw new IllegalArgumentException("Exactly one recalculated result must match the history kind");
        }
    }
}
