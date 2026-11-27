package scheduler.storage;

import java.io.IOException;
import java.io.ByteArrayInputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Clock;
import java.time.DateTimeException;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

import scheduler.model.AlgorithmType;
import scheduler.model.ComparisonResult;
import scheduler.model.Formats;
import scheduler.model.Scenario;
import scheduler.model.SimulationResult;

/** Synchronized local run history with bounded atomic-write recovery (DES-05 section 5). */
public final class HistoryStore {
    public static final String HEADER = "entry_id,saved_at,kind,algorithm,quantum,scenario_name,process_count,"
            + "average_waiting_time,average_turnaround_time,average_response_time,cpu_utilization_percent,"
            + "throughput_processes_per_time_unit,makespan,scenario_file";
    private static final DateTimeFormatter ID_TIME = DateTimeFormatter.ofPattern("uuuuMMdd-HHmmss", Locale.ROOT);
    private static final int MAX_BYTES = 5 * 1024 * 1024;
    private static final Object HISTORY_LOCK_MONITOR = new Object();
    private final Path directory;
    private final Path index;
    private final AppLog log;
    private final TextFileWriter writer;
    private final Clock clock;
    private boolean backupMade;
    private boolean savingEnabled = true;
    private String disabledReason;

    private record SourceRow(int lineNumber, String original, List<String> fields, HistoryRow row) { }
    private record Snapshot(List<HistoryEntry> entries, List<String> validRows, String original,
                            int skipped, List<String> warnings) { }
    @FunctionalInterface
    private interface HistoryOperation<T, E extends Exception> {
        T run() throws StorageException, E;
    }

    public HistoryStore(Path historyDir, AppLog log) {
        this(historyDir, log, AtomicFileWriter::writeString, Clock.systemDefaultZone());
    }

    HistoryStore(Path historyDir, AppLog log, TextFileWriter writer, Clock clock) {
        directory = Objects.requireNonNull(historyDir, "historyDir").toAbsolutePath().normalize();
        index = directory.resolve("history-index.csv");
        this.log = Objects.requireNonNull(log, "log");
        this.writer = Objects.requireNonNull(writer, "writer");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    public synchronized HistoryLoadResult load() {
        try {
            Snapshot snapshot = withHistoryLock(this::read);
            return new HistoryLoadResult(snapshot.entries(), snapshot.warnings(), savingEnabled);
        } catch (StorageException failure) {
            log.error("history", failure.userMessage(), failure);
            return new HistoryLoadResult(List.of(), List.of(failure.userMessage()), false);
        }
    }

    public synchronized HistoryEntry save(SimulationResult result, OffsetDateTime at) throws StorageException {
        return withHistoryLock(() -> save(result.scenario(), HistoryEntry.Kind.SIMULATION,
                List.of(HistoryRow.from(result)), at));
    }

    public synchronized HistoryEntry save(ComparisonResult result, OffsetDateTime at) throws StorageException {
        List<HistoryRow> rows = new ArrayList<>();
        for (AlgorithmType type : AlgorithmType.values()) {
            rows.add(HistoryRow.from(result.results().get(type)));
        }
        return withHistoryLock(() -> save(result.scenario(), HistoryEntry.Kind.COMPARISON, rows, at));
    }

    private <T, E extends Exception> T withHistoryLock(HistoryOperation<T, E> operation) throws StorageException, E {
        // File locks are JVM-wide, so independent stores must wait here before locking a shared file.
        synchronized (HISTORY_LOCK_MONITOR) {
            boolean operationStarted = false;
            try {
                Files.createDirectories(directory);
                Path lockPath = directory.resolve("history-index.lock");
                try (FileChannel channel = FileChannel.open(lockPath, StandardOpenOption.CREATE, StandardOpenOption.WRITE);
                     FileLock lock = channel.lock()) {
                    if (!lock.isValid()) { throw new IOException("History lock is invalid"); }
                    operationStarted = true;
                    return operation.run();
                }
            } catch (IOException | SecurityException failure) {
                String message = operationStarted
                        ? "Could not finish the shared history operation. Refresh history before retrying."
                        : "Could not lock the shared history. Check that the history directory is writable.";
                throw new StorageException(message + " " + failure.getMessage(), failure, !operationStarted);
            }
        }
    }

    private HistoryEntry save(Scenario scenario, HistoryEntry.Kind kind, List<HistoryRow> rows,
                              OffsetDateTime at) throws StorageException {
        Snapshot current = read();
        requireSaving();
        Path copies = directory.resolve("scenarios");
        try {
            Files.createDirectories(copies);
        } catch (IOException | SecurityException e) {
            throw new StorageException("Could not create the history scenario directory: " + e.getMessage(), e, true);
        }
        String id = uniqueId(ID_TIME.format(at), current.entries());
        Path scenarioFile = copies.resolve(id + ".csv");
        writer.write(scenarioFile, ScenarioCsvFormat.serialize(scenario));
        HistoryEntry entry = new HistoryEntry(id, at, kind, scenario.name(), scenario.quantum(),
                scenario.processes().size(), rows, scenarioFile, true);
        try {
            backup(current);
            List<String> lines = new ArrayList<>(current.validRows());
            for (HistoryRow row : rows) {
                lines.add(encode(entry, row));
            }
            writer.write(index, contents(lines));
            return entry;
        } catch (StorageException failure) {
            throw failedSave(failure, scenarioFile);
        }
    }

    public synchronized void delete(HistoryEntry entry) throws StorageException {
        withHistoryLock(() -> {
            deleteLocked(entry);
            return null;
        });
    }

    private void deleteLocked(HistoryEntry entry) throws StorageException {
        Snapshot current = read();
        requireSaving();
        HistoryEntry stored = current.entries().stream().filter(e -> e.entryId().equals(entry.entryId()))
                .findFirst().orElseThrow(() -> new IllegalArgumentException("History entry no longer exists"));
        backup(current);
        List<String> kept = new ArrayList<>();
        for (String text : current.validRows()) {
            try {
                if (!CsvCodec.parseLine(text).get(0).equals(stored.entryId())) {
                    kept.add(text);
                }
            } catch (CsvFormatException impossible) {
                throw new IllegalStateException("Validated history row changed in memory", impossible);
            }
        }
        try {
            writer.write(index, contents(kept));
        } catch (StorageException failure) {
            if (!failure.targetKnownUnchanged()) {
                disable("History publication outcome is uncertain; inspection/reload is required before retrying.");
            }
            throw failure;
        }
        try {
            Files.deleteIfExists(stored.scenarioFile());
        } catch (IOException | SecurityException failure) {
            log.warn("history", "Could not remove orphan scenario copy " + stored.scenarioFile()
                    + ": " + failure.getMessage());
        }
    }

    public synchronized ScenarioLoadResult loadScenario(HistoryEntry entry)
            throws StorageException, ScenarioFormatException {
        return withHistoryLock(() -> loadScenarioLocked(entry));
    }

    private ScenarioLoadResult loadScenarioLocked(HistoryEntry entry)
            throws StorageException, ScenarioFormatException {
        Snapshot current = read();
        HistoryEntry stored = current.entries().stream().filter(e -> e.entryId().equals(entry.entryId()))
                .findFirst().orElseThrow(() -> new IllegalArgumentException("History entry no longer exists"));
        if (!Files.isRegularFile(stored.scenarioFile())) {
            throw new StorageException("The scenario file for this entry is missing.", null, true);
        }
        return new ScenarioFileStore().load(stored.scenarioFile());
    }

    private Snapshot read() {
        List<String> warnings = new ArrayList<>();
        if (!savingEnabled) {
            return empty(List.of(disabledReason));
        }
        if (!Files.exists(index)) {
            return empty(warnings);
        }
        try {
            if (Files.size(index) > MAX_BYTES) {
                disable("History index is larger than 5 MiB and was not loaded. Move it elsewhere to start a new history.");
                return empty(List.of(disabledReason));
            }
            byte[] bytes = Files.readAllBytes(index);
            if (bytes.length > MAX_BYTES) {
                disable("History index is larger than 5 MiB and was not loaded. Move it elsewhere to start a new history.");
                return empty(List.of(disabledReason));
            }
            String text;
            try (Reader reader = new InputStreamReader(new ByteArrayInputStream(bytes),
                    StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                            .onUnmappableCharacter(CodingErrorAction.REPORT))) {
                StringBuilder decoded = new StringBuilder();
                char[] buffer = new char[4096];
                int count;
                while ((count = reader.read(buffer)) >= 0) {
                    decoded.append(buffer, 0, count);
                }
                text = decoded.toString();
            } catch (CharacterCodingException invalid) {
                return corrupt(invalid);
            }
            if (text.startsWith("\uFEFF")) {
                text = text.substring(1);
            }
            String[] lines = text.split("\\r\\n|\\r|\\n", -1);
            if (lines.length == 0 || !lines[0].equals(HEADER)) {
                return corrupt(new IOException("Unexpected history header"));
            }
            return parse(lines, text, warnings);
        } catch (IOException | SecurityException failure) {
            disable("History is unavailable: " + failure.getMessage());
            log.error("history", disabledReason, failure);
            return empty(List.of(disabledReason));
        }
    }

    private Snapshot parse(String[] lines, String original, List<String> warnings) {
        Map<String, List<SourceRow>> groups = new LinkedHashMap<>();
        int skipped = 0;
        for (int i = 1; i < lines.length; i++) {
            if (i == lines.length - 1 && lines[i].isEmpty()) {
                continue;
            }
            try {
                List<String> f = CsvCodec.parseLine(lines[i]);
                SourceRow row = decode(i + 1, lines[i], f);
                groups.computeIfAbsent(f.get(0), key -> new ArrayList<>()).add(row);
            } catch (CsvFormatException | IllegalArgumentException | DateTimeException failure) {
                skipped++;
                log.warn("history", "Line " + (i + 1) + ": " + failure.getMessage());
            }
        }
        List<HistoryEntry> entries = new ArrayList<>();
        List<SourceRow> valid = new ArrayList<>();
        for (List<SourceRow> rows : groups.values()) {
            try {
                HistoryEntry entry = group(rows);
                entries.add(entry);
                valid.addAll(rows);
            } catch (IllegalArgumentException failure) {
                skipped += rows.size();
                for (SourceRow row : rows) {
                    log.warn("history", "Line " + row.lineNumber() + ": " + failure.getMessage());
                }
            }
        }
        entries.sort(Comparator.comparing(HistoryEntry::savedAt, Comparator.reverseOrder())
                .thenComparing(HistoryEntry::entryId, Comparator.reverseOrder()));
        valid.sort(Comparator.comparingInt(SourceRow::lineNumber));
        if (skipped > 0) {
            warnings.add(skipped + " history rows could not be read and were skipped. Details are in data/logs/app.log.");
        }
        return new Snapshot(List.copyOf(entries), valid.stream().map(SourceRow::original).toList(),
                original, skipped, List.copyOf(warnings));
    }

    private SourceRow decode(int number, String original, List<String> f) {
        if (f.size() != 14) {
            throw new IllegalArgumentException("Expected 14 history values");
        }
        if (!f.get(0).matches("[0-9]{8}-[0-9]{6}(-[0-9]{1,3})?")
                || !f.get(13).equals("scenarios/" + f.get(0) + ".csv")) {
            throw new IllegalArgumentException("Invalid entry ID or scenario_file");
        }
        OffsetDateTime.parse(f.get(1));
        HistoryEntry.Kind.valueOf(f.get(2));
        HistoryRow row = new HistoryRow(AlgorithmType.valueOf(f.get(3)), f.get(7), f.get(8), f.get(9),
                f.get(10), f.get(11), Integer.parseInt(f.get(12)));
        return new SourceRow(number, original, List.copyOf(f), row);
    }

    private HistoryEntry group(List<SourceRow> rows) {
        List<String> first = rows.get(0).fields();
        for (SourceRow row : rows) {
            for (int i : new int[] {0, 1, 2, 4, 5, 6, 13}) {
                if (!first.get(i).equals(row.fields().get(i))) {
                    throw new IllegalArgumentException("Inconsistent history group metadata");
                }
            }
        }
        List<HistoryRow> metrics = rows.stream().map(SourceRow::row)
                .sorted(Comparator.comparing(HistoryRow::algorithm)).toList();
        Path scenarioFile = directory.resolve(first.get(13));
        return new HistoryEntry(first.get(0), OffsetDateTime.parse(first.get(1)),
                HistoryEntry.Kind.valueOf(first.get(2)), first.get(5), Integer.parseInt(first.get(4)),
                Integer.parseInt(first.get(6)), metrics, scenarioFile, Files.isRegularFile(scenarioFile));
    }

    private Snapshot corrupt(Exception reason) {
        Path renamed = directory.resolve("history-index.corrupt-" + ID_TIME.format(OffsetDateTime.now(clock)) + ".csv");
        try {
            Files.move(index, renamed);
            String warning = "The history index could not be read. It was renamed to " + renamed.getFileName()
                    + " and a new history was started.";
            log.warn("history", warning);
            return empty(List.of(warning));
        } catch (IOException | SecurityException failure) {
            failure.addSuppressed(reason);
            disable("History is unavailable because its corrupt index could not be renamed: " + failure.getMessage());
            log.error("history", disabledReason, failure);
            return empty(List.of(disabledReason));
        }
    }

    private void backup(Snapshot snapshot) throws StorageException {
        if (snapshot.skipped() > 0 && !backupMade) {
            Path target = directory.resolve("history-index.backup-"
                    + ID_TIME.format(OffsetDateTime.now(clock)) + ".csv");
            if (Files.exists(target)) {
                throw new StorageException("A history backup already exists at " + target
                        + ". Inspect it before retrying.", null, true);
            }
            writer.write(target, snapshot.original());
            backupMade = true;
        }
    }

    private StorageException failedSave(StorageException failure, Path scenarioFile) {
        String message = "The run could not be added to history: " + failure.userMessage()
                + ". The in-memory history list was not updated. Check the history files before retrying.";
        if (failure.targetKnownUnchanged()) {
            try {
                Files.deleteIfExists(scenarioFile);
            } catch (IOException | SecurityException cleanup) {
                failure.addSuppressed(cleanup);
                message += " Could not remove orphan scenario copy: " + scenarioFile + ".";
                log.warn("history", "Could not remove orphan scenario copy " + scenarioFile);
            }
        } else {
            disable("History publication outcome is uncertain; inspection/reload is required before retrying.");
            message += " " + disabledReason + " Scenario copy retained: " + scenarioFile + ".";
        }
        return new StorageException(message, failure, failure.targetKnownUnchanged());
    }

    private String uniqueId(String base, List<HistoryEntry> entries) throws StorageException {
        for (int suffix = 1; suffix <= 999; suffix++) {
            String candidate = suffix == 1 ? base : base + "-" + suffix;
            if (entries.stream().noneMatch(e -> e.entryId().equals(candidate))
                    && !Files.exists(directory.resolve("scenarios").resolve(candidate + ".csv"))) {
                return candidate;
            }
        }
        throw new StorageException("Too many history entries in the same second. Try again later.", null, true);
    }

    private static String encode(HistoryEntry entry, HistoryRow row) {
        return CsvCodec.formatRow(List.of(entry.entryId(), Formats.timestamp(entry.savedAt()), entry.kind().name(),
                row.algorithm().code(), Integer.toString(entry.quantum()), entry.scenarioName(),
                Integer.toString(entry.processCount()), row.averageWaiting(), row.averageTurnaround(),
                row.averageResponse(), row.cpuUtilizationPercent(), row.throughput(), Integer.toString(row.makespan()),
                "scenarios/" + entry.entryId() + ".csv"));
    }

    private static String contents(List<String> lines) {
        return HEADER + "\r\n" + (lines.isEmpty() ? "" : String.join("\r\n", lines) + "\r\n");
    }

    private static Snapshot empty(List<String> warnings) {
        return new Snapshot(List.of(), List.of(), "", 0, List.copyOf(warnings));
    }

    private void disable(String reason) {
        savingEnabled = false;
        disabledReason = reason;
    }

    private void requireSaving() throws StorageException {
        if (!savingEnabled) {
            throw new StorageException(disabledReason, null, true);
        }
    }
}
