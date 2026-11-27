package scheduler.controller;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import scheduler.engine.ComparisonService;
import scheduler.engine.Fixtures;
import scheduler.engine.SchedulerEngine;
import scheduler.model.AlgorithmType;
import scheduler.model.ComparisonResult;
import scheduler.model.Scenario;
import scheduler.model.SimulationResult;
import scheduler.storage.AppLog;
import scheduler.storage.AtomicFileWriter;
import scheduler.storage.HistoryEntry;
import scheduler.storage.HistoryStore;
import scheduler.storage.ResultExporter;
import scheduler.storage.ScenarioFileStore;
import scheduler.storage.ScenarioFormatException;
import scheduler.storage.ScenarioLoadResult;
import scheduler.storage.StorageException;
import scheduler.testing.Check;
import scheduler.testing.TempDir;
import scheduler.testing.TestSuite;

/** Integration checks for compute/apply boundaries, stale results and recalculated history. */
public final class AppControllerTest implements TestSuite {
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-10-16T16:30:00Z"), ZoneOffset.ofHours(3));
    @Override public String name() { return "AppControllerTest"; }
    @Override public List<Test> tests() {
        return List.of(
                new Test("TC-FILE-07 failed open preserves editor and results", AppControllerTest::failedOpen),
                new Test("TC-HIS-02 reopen recalculates without mismatch", AppControllerTest::reopen),
                new Test("TC-HIS-08 edited metrics warn and show recalculated values", AppControllerTest::mismatch),
                new Test("UNIT controller compute/apply and playback loading", AppControllerTest::computeApply),
                new Test("UNIT controller stale checks ignore name and FCFS quantum", AppControllerTest::stale),
                new Test("UNIT controller failed save preserves dirty and file state", AppControllerTest::failedSave),
                new Test("UNIT controller history apply notifications and deletion", AppControllerTest::history));
    }
    private static AppController controller(Path root) {
        SchedulerEngine engine = new SchedulerEngine();
        AppLog log = new AppLog(root.resolve("logs"));
        return new AppController(new ScenarioEditor(), new PlaybackController(), engine,
                new ComparisonService(engine), new ScenarioFileStore(), new ResultExporter(),
                new HistoryStore(root.resolve("history"), log), log, CLOCK);
    }
    private static void failedOpen() throws Exception {
        try (TempDir directory = new TempDir()) {
            AppController controller = controller(directory.path());
            controller.editor().replaceWith(Fixtures.f01(2), null);
            controller.editor().setName("Edited");
            SimulationResult result = controller.simulate(controller.editor().snapshot(), AlgorithmType.RR);
            controller.acceptSimulation(result);
            Scenario before = controller.editor().snapshot();
            Path invalid = directory.resolve("invalid.csv");
            AtomicFileWriter.writeString(invalid, "process_id,arrival_time,burst_time\r\nP1,wrong,6\r\n");
            Check.throwsType(ScenarioFormatException.class, () -> controller.loadScenario(invalid), "bad open");
            Check.equal(before, controller.editor().snapshot(), "editor unchanged");
            Check.isTrue(controller.editor().isDirty(), "dirty retained");
            Check.same(result, controller.simulation().orElseThrow(), "result retained");
        }
    }
    private static void reopen() throws Exception {
        try (TempDir directory = new TempDir()) {
            AppController controller = controller(directory.path());
            SimulationResult result = controller.simulate(Fixtures.f01(2), AlgorithmType.RR);
            HistoryEntry entry = controller.saveToHistory(result);
            ReopenedEntry reopened = controller.reopen(entry);
            Check.isFalse(reopened.metricsMismatch(), "matching metrics");
            Check.equal(10L, reopened.simulation().summary().totalWaiting(), "literal waiting total");
            Check.isTrue(controller.simulation().isEmpty(), "compute alone doesn't apply");
            controller.acceptReopened(reopened);
            Check.same(reopened.simulation(), controller.simulation().orElseThrow(), "applied recalculation");
            Check.equal(PlaybackState.READY, controller.playback().state(), "ready after open");
            Check.isTrue(controller.editor().file().isEmpty(), "history copy not editor save target");
            ComparisonResult comparison = controller.compare(Fixtures.f01(2));
            ReopenedEntry all = controller.reopen(controller.saveToHistory(comparison));
            Check.isFalse(all.metricsMismatch(), "comparison matching metrics");
            controller.acceptReopened(all);
            Check.same(all.comparison(), controller.comparison().orElseThrow(), "comparison applied");
        }
    }
    private static void mismatch() throws Exception {
        try (TempDir directory = new TempDir()) {
            AppController controller = controller(directory.path());
            HistoryEntry cached = controller.saveToHistory(controller.simulate(Fixtures.f01(2), AlgorithmType.RR));
            Path index = directory.resolve("history/history-index.csv");
            String original = Files.readString(index);
            AtomicFileWriter.writeString(index, original.replace(",3.3333,6.6667,1.0000,", ",9.9999,6.6667,1.0000,"));
            HistoryEntry edited = controller.loadHistory().entries().get(0);
            ReopenedEntry reopened = controller.reopen(edited);
            Check.isTrue(reopened.metricsMismatch(), "edited waiting detected");
            Check.isTrue(controller.reopen(cached).metricsMismatch(), "cached list row refreshes before open");
            Check.equal("3.3333", scheduler.model.Formats.decimal4(reopened.simulation().summary().averageWaiting()),
                    "recalculated literal");
            controller.acceptReopened(reopened);
            Check.equal(List.of("Stored results for this entry differ from the recalculated results "
                    + "(the files may have been edited). The recalculated results are shown."),
                    controller.warnings(), "mismatch warning");
        }
    }
    private static void computeApply() throws Exception {
        try (TempDir directory = new TempDir()) {
            AppController controller = controller(directory.path());
            Scenario scenario = Fixtures.f01(2);
            controller.editor().replaceWith(scenario, null);
            SimulationResult result = controller.simulate(scenario, AlgorithmType.RR);
            Check.isTrue(controller.simulation().isEmpty(), "simulation not applied early");
            controller.acceptSimulation(result);
            Check.same(result, controller.playback().result().orElseThrow(), "same playback result");
            Check.equal(PlaybackState.READY, controller.playback().state(), "ready");
            Check.equal(0, controller.playback().time(), "time zero");
            Path path = directory.resolve("saved.csv");
            controller.editor().setName("Changed");
            controller.saveScenario(controller.editor().snapshot(), path);
            Check.isTrue(controller.editor().isDirty(), "write alone doesn't change editor");
            controller.acceptSaved(path);
            Check.isFalse(controller.editor().isDirty(), "accept save clears dirty");
            ScenarioLoadResult loaded = controller.loadScenario(path);
            controller.acceptLoadedScenario(loaded, path);
            Check.equal("Changed", controller.editor().name(), "loaded name");
            Path export = directory.resolve("results.csv");
            controller.exportResults(result, export);
            Check.isTrue(Files.readString(export).contains("# generated_at=2026-10-16T19:30:00+03:00\r\n"),
                    "fixed clock exported");
        }
    }
    private static void stale() throws Exception {
        try (TempDir directory = new TempDir()) {
            AppController controller = controller(directory.path());
            controller.editor().replaceWith(Fixtures.f01(2), null);
            controller.acceptSimulation(controller.simulate(controller.editor().snapshot(), AlgorithmType.FCFS));
            controller.acceptComparison(controller.compare(controller.editor().snapshot()));
            Check.isFalse(controller.isSimulationStale(AlgorithmType.FCFS), "fresh simulation");
            Check.isFalse(controller.isComparisonStale(), "fresh comparison");
            controller.editor().setName("Renamed");
            Check.isFalse(controller.isSimulationStale(AlgorithmType.FCFS), "name irrelevant");
            Check.isFalse(controller.isComparisonStale(), "comparison name irrelevant");
            controller.editor().setQuantum(3);
            Check.isFalse(controller.isSimulationStale(AlgorithmType.FCFS), "FCFS quantum irrelevant");
            Check.isTrue(controller.isComparisonStale(), "comparison quantum relevant");
            Check.isTrue(controller.isSimulationStale(AlgorithmType.SJF), "selection relevant");
            controller.acceptSimulation(controller.simulate(controller.editor().snapshot(), AlgorithmType.RR));
            controller.editor().setQuantum(4);
            Check.isTrue(controller.isSimulationStale(AlgorithmType.RR), "RR quantum relevant");
            controller.editor().update(0, "P1", "0", "5");
            Check.isTrue(controller.isComparisonStale(), "process change relevant");
        }
    }
    private static void failedSave() throws Exception {
        try (TempDir directory = new TempDir()) {
            AppController controller = controller(directory.path());
            controller.editor().replaceWith(Fixtures.f01(2), null);
            controller.editor().setName("Dirty");
            Check.throwsType(StorageException.class,
                    () -> controller.saveScenario(controller.editor().snapshot(), directory.path()), "directory target");
            Check.isTrue(controller.editor().isDirty(), "failed save remains dirty");
            Check.isTrue(controller.editor().file().isEmpty(), "failed save has no file");
        }
    }
    private static void history() throws Exception {
        try (TempDir directory = new TempDir()) {
            AppController controller = controller(directory.path());
            HistoryEntry first = controller.saveToHistory(controller.simulate(Fixtures.f01(2), AlgorithmType.RR));
            HistoryEntry second = controller.saveToHistory(controller.compare(Fixtures.f01(2)));
            Check.isTrue(controller.history().isEmpty(), "history not applied early");
            controller.acceptHistoryEntry(first);
            controller.acceptHistoryEntry(second);
            Check.equal(List.of(second, first), controller.history(), "newest and ID descending");
            Check.unmodifiable(controller.history(), "history immutable");
            controller.setHistoryBusy(true);
            Check.isTrue(controller.isHistoryBusy(), "history busy");
            controller.deleteHistoryEntry(first);
            Check.equal(2, controller.history().size(), "delete compute doesn't apply");
            controller.acceptDeletedHistoryEntry(first);
            controller.setHistoryBusy(false);
            Check.equal(List.of(second), controller.history(), "delete applied");
            controller.acceptHistory(controller.loadHistory());
            Check.equal(1, controller.history().size(), "disk matches applied list");
        }
    }
}
