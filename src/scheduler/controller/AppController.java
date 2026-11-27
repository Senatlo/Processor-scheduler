package scheduler.controller;

import java.nio.file.Path;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import scheduler.engine.ComparisonService;
import scheduler.engine.SchedulerEngine;
import scheduler.model.AlgorithmType;
import scheduler.model.ComparisonResult;
import scheduler.model.Scenario;
import scheduler.model.SimulationResult;
import scheduler.storage.AppLog;
import scheduler.storage.HistoryEntry;
import scheduler.storage.HistoryLoadResult;
import scheduler.storage.HistoryRow;
import scheduler.storage.HistoryStore;
import scheduler.storage.ResultExporter;
import scheduler.storage.ScenarioFileStore;
import scheduler.storage.ScenarioFormatException;
import scheduler.storage.ScenarioLoadResult;
import scheduler.storage.StorageException;

/** Use-case facade: compute methods do background work; accept methods alone change EDT state (DES-02 §4.3). */
public final class AppController {
    private final ScenarioEditor editor;
    private final PlaybackController playback;
    private final SchedulerEngine engine;
    private final ComparisonService comparisons;
    private final ScenarioFileStore files;
    private final ResultExporter exporter;
    private final HistoryStore historyStore;
    private final AppLog log;
    private final Clock clock;
    private final List<Runnable> listeners = new ArrayList<>();
    private SimulationResult simulation;
    private ComparisonResult comparison;
    private List<HistoryEntry> history = List.of();
    private List<String> warnings = List.of();
    private boolean historyBusy;
    private boolean savingEnabled = true;

    public AppController(ScenarioEditor editor, PlaybackController playback, SchedulerEngine engine,
                         ComparisonService comparisons, ScenarioFileStore files, ResultExporter exporter,
                         HistoryStore historyStore, AppLog log, Clock clock) {
        this.editor = Objects.requireNonNull(editor, "editor");
        this.playback = Objects.requireNonNull(playback, "playback");
        this.engine = Objects.requireNonNull(engine, "engine");
        this.comparisons = Objects.requireNonNull(comparisons, "comparisons");
        this.files = Objects.requireNonNull(files, "files");
        this.exporter = Objects.requireNonNull(exporter, "exporter");
        this.historyStore = Objects.requireNonNull(historyStore, "historyStore");
        this.log = Objects.requireNonNull(log, "log");
        this.clock = Objects.requireNonNull(clock, "clock");
        editor.addChangeListener(this::notifyListeners);
    }

    public ScenarioEditor editor() { return editor; }
    public PlaybackController playback() { return playback; }
    public Optional<SimulationResult> simulation() { return Optional.ofNullable(simulation); }
    public Optional<ComparisonResult> comparison() { return Optional.ofNullable(comparison); }
    public List<HistoryEntry> history() { return history; }
    public List<String> warnings() { return warnings; }
    public boolean isHistoryBusy() { return historyBusy; }
    public boolean historySavingEnabled() { return savingEnabled; }
    public void setHistoryBusy(boolean busy) {
        if (busy != historyBusy) { historyBusy = busy; notifyListeners(); }
    }

    public SimulationResult simulate(Scenario scenario, AlgorithmType algorithm) {
        return engine.simulate(scenario, algorithm);
    }
    public ComparisonResult compare(Scenario scenario) { return comparisons.compare(scenario); }
    public ScenarioLoadResult loadScenario(Path path) throws StorageException, ScenarioFormatException {
        return files.load(path);
    }
    public void saveScenario(Scenario scenario, Path path) throws StorageException { files.save(scenario, path); }
    public void exportResults(SimulationResult result, Path path) throws StorageException {
        exporter.writeTo(path, exporter.resultsCsv(result, OffsetDateTime.now(clock)));
    }
    public void exportEventLog(SimulationResult result, Path path) throws StorageException {
        exporter.writeTo(path, exporter.eventLogText(result, OffsetDateTime.now(clock)));
    }
    public void exportComparison(ComparisonResult result, Path path) throws StorageException {
        exporter.writeTo(path, exporter.comparisonCsv(result, OffsetDateTime.now(clock)));
    }
    public HistoryLoadResult loadHistory() throws StorageException { return historyStore.load(); }
    public HistoryEntry saveToHistory(SimulationResult result) throws StorageException {
        return historyStore.save(result, OffsetDateTime.now(clock));
    }
    public HistoryEntry saveToHistory(ComparisonResult result) throws StorageException {
        return historyStore.save(result, OffsetDateTime.now(clock));
    }
    public void deleteHistoryEntry(HistoryEntry entry) throws StorageException { historyStore.delete(entry); }

    public ReopenedEntry reopen(HistoryEntry entry) throws StorageException, ScenarioFormatException {
        String entryId = entry.entryId();
        entry = historyStore.load().entries().stream().filter(current -> current.entryId().equals(entryId))
                .findFirst().orElseThrow(() -> new StorageException("This history entry is no longer available.",
                        null, true));
        ScenarioLoadResult loaded = historyStore.loadScenario(entry);
        SimulationResult single = null;
        ComparisonResult all = null;
        boolean mismatch = false;
        if (entry.kind() == HistoryEntry.Kind.SIMULATION) {
            single = simulate(loaded.scenario(), entry.rows().get(0).algorithm());
            mismatch = !entry.rows().get(0).matches(single);
        } else {
            all = compare(loaded.scenario());
            for (HistoryRow row : entry.rows()) { mismatch |= !row.matches(all.results().get(row.algorithm())); }
        }
        return new ReopenedEntry(entry, loaded.scenario(), single, all, mismatch, loaded.warnings());
    }

    public void acceptSimulation(SimulationResult result) {
        simulation = Objects.requireNonNull(result, "result");
        playback.load(result);
        notifyListeners();
    }
    public void acceptComparison(ComparisonResult result) {
        comparison = Objects.requireNonNull(result, "result");
        notifyListeners();
    }
    public void acceptLoadedScenario(ScenarioLoadResult loaded, Path path) {
        warnings = loaded.warnings();
        editor.replaceWith(loaded.scenario(), path);
    }
    public void acceptSaved(Path path) { editor.markSaved(path); }
    public void acceptHistory(HistoryLoadResult loaded) {
        history = loaded.entries();
        warnings = loaded.warnings();
        savingEnabled = loaded.savingEnabled();
        notifyListeners();
    }
    public void acceptHistoryEntry(HistoryEntry entry) {
        List<HistoryEntry> updated = new ArrayList<>(history);
        updated.removeIf(old -> old.entryId().equals(entry.entryId()));
        updated.add(entry);
        updated.sort(Comparator.comparing(HistoryEntry::savedAt).thenComparing(HistoryEntry::entryId).reversed());
        history = List.copyOf(updated);
        notifyListeners();
    }
    public void acceptDeletedHistoryEntry(HistoryEntry entry) {
        history = history.stream().filter(old -> !old.entryId().equals(entry.entryId())).toList();
        notifyListeners();
    }
    public void acceptReopened(ReopenedEntry opened) {
        List<String> messages = new ArrayList<>(opened.warnings());
        if (opened.metricsMismatch()) {
            messages.add("Stored results for this entry differ from the recalculated results "
                    + "(the files may have been edited). The recalculated results are shown.");
        }
        warnings = List.copyOf(messages);
        editor.replaceWith(opened.scenario(), null);
        if (opened.simulation() != null) { acceptSimulation(opened.simulation()); }
        else { acceptComparison(opened.comparison()); }
    }

    public boolean isSimulationStale(AlgorithmType selected) {
        return simulation != null && (simulation.algorithm() != selected
                || !simulation.scenario().processes().equals(editor.processes())
                || (simulation.algorithm() == AlgorithmType.RR && simulation.quantum() != editor.quantum()));
    }
    public boolean isComparisonStale() {
        return comparison != null && (!comparison.scenario().processes().equals(editor.processes())
                || comparison.scenario().quantum() != editor.quantum());
    }
    public void addChangeListener(Runnable listener) { listeners.add(Objects.requireNonNull(listener, "listener")); }
    private void notifyListeners() { for (Runnable listener : List.copyOf(listeners)) { listener.run(); } }
}
