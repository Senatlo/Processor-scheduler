package scheduler.storage;

import java.util.List;

/** Immutable history snapshot and any recovery warnings. */
public record HistoryLoadResult(List<HistoryEntry> entries, List<String> warnings, boolean savingEnabled) {
    public HistoryLoadResult {
        entries = List.copyOf(entries);
        warnings = List.copyOf(warnings);
    }
}
