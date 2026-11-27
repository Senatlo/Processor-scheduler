package scheduler.storage;

import java.nio.file.Path;
import java.time.OffsetDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;

import scheduler.model.AlgorithmType;
import scheduler.model.Limits;

/** One saved run; comparison runs have three rows with one shared scenario copy. */
public record HistoryEntry(String entryId, OffsetDateTime savedAt, Kind kind, String scenarioName,
                           int quantum, int processCount, List<HistoryRow> rows, Path scenarioFile,
                           boolean scenarioFileExists) {
    public enum Kind { SIMULATION, COMPARISON }

    public HistoryEntry {
        Objects.requireNonNull(entryId, "entryId");
        Objects.requireNonNull(savedAt, "savedAt");
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(scenarioFile, "scenarioFile");
        rows = List.copyOf(rows);
        if (!entryId.matches("[0-9]{8}-[0-9]{6}(-[0-9]{1,3})?") || !Limits.isValidName(scenarioName)
                || !Limits.isValidQuantum(quantum) || processCount < 1 || processCount > 100) {
            throw new IllegalArgumentException("Invalid history entry metadata");
        }
        if (rows.size() != (kind == Kind.SIMULATION ? 1 : 3)) {
            throw new IllegalArgumentException("Wrong number of rows for history kind");
        }
        HashSet<AlgorithmType> algorithms = new HashSet<>();
        for (HistoryRow row : rows) {
            if (!algorithms.add(row.algorithm())) {
                throw new IllegalArgumentException("Duplicate history algorithm");
            }
        }
    }
}
