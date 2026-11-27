package scheduler.storage;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.stream.Stream;

import scheduler.engine.ComparisonService;
import scheduler.engine.Fixtures;
import scheduler.engine.SchedulerEngine;
import scheduler.model.AlgorithmType;
import scheduler.model.SimulationResult;
import scheduler.testing.Check;
import scheduler.testing.TempDir;
import scheduler.testing.TestSuite;

/** Actual temporary-file integration and injected index publication failures (QA-02 section 5.5). */
public final class HistoryStoreTest implements TestSuite {
    private static final OffsetDateTime T1 = OffsetDateTime.parse("2026-10-16T19:30:00+03:00");
    private static final OffsetDateTime T2 = OffsetDateTime.parse("2026-10-16T19:35:12+03:00");
    private static final Clock CLOCK = Clock.fixed(T1.toInstant(), ZoneOffset.ofHours(3));

    @Override public String name() { return "HistoryStoreTest"; }

    @Override public List<Test> tests() {
        return List.of(new Test("TC-HIS-01 simulation and comparison save/reload newest first", HistoryStoreTest::saveLoad),
                new Test("TC-HIS-03 bad rows are skipped and backed up before save", HistoryStoreTest::badRows),
                new Test("TC-HIS-04 missing scenario stays listed and cannot open", HistoryStoreTest::missing),
                new Test("TC-HIS-05 corrupt header is renamed before new history", HistoryStoreTest::badHeader),
                new Test("TC-HIS-06 deleting entries backs up malformed rows", HistoryStoreTest::delete),
                new Test("TC-HIS-07 known index failure removes copy and preserves index", HistoryStoreTest::knownFailure),
                new Test("TC-HIS-07 uncertain index outcome retains copy and disables mutations",
                        HistoryStoreTest::uncertainFailure),
                new Test("TC-HIS-07 cleanup failure reports orphan path", HistoryStoreTest::cleanupFailure),
                new Test("TC-HIS-09 oversized index is untouched and disables saving", HistoryStoreTest::oversized),
                new Test("TC-HIS-10 invalid UTF-8 is renamed", HistoryStoreTest::badUtf8),
                new Test("TC-HIS-10 failed corrupt rename leaves original untouched", HistoryStoreTest::renameFailure),
                new Test("TC-HIS-11 partial comparison is skipped as a group", HistoryStoreTest::partialComparison),
                new Test("TC-HIS-12 same-second IDs have collision suffixes", HistoryStoreTest::collision),
                new Test("TC-HIS-12 overlapping stores preserve both saves", HistoryStoreTest::overlappingSaves),
                new Test("UNIT history malformed timestamp is skipped rather than escaping", HistoryStoreTest::badTimestamp),
                new Test("UNIT history re-reads external changes on every mutation", HistoryStoreTest::reread));
    }

    private static SimulationResult simulation() {
        return new SchedulerEngine().simulate(Fixtures.f01(2), AlgorithmType.RR);
    }

    private static HistoryStore store(TempDir temporary) {
        return store(temporary, AtomicFileWriter::writeString);
    }

    private static HistoryStore store(TempDir temporary, TextFileWriter writer) {
        return new HistoryStore(temporary.resolve("history"), new AppLog(temporary.resolve("logs")), writer, CLOCK);
    }

    private static Path index(TempDir temporary) {
        return temporary.resolve("history/history-index.csv");
    }

    private static void saveLoad() throws Exception {
        try (TempDir t = new TempDir()) {
            HistoryStore s = store(t);
            HistoryEntry first = s.save(simulation(), T1);
            HistoryEntry second = s.save(new ComparisonService(new SchedulerEngine()).compare(Fixtures.f07()), T2);
            HistoryLoadResult loaded = s.load();
            Check.equal(List.of(second.entryId(), first.entryId()), loaded.entries().stream()
                    .map(HistoryEntry::entryId).toList(), "sorted IDs");
            Check.equal(5L, Files.readString(index(t)).lines().count(), "header and four data rows");
            Check.isTrue(Files.isRegularFile(first.scenarioFile()) && Files.isRegularFile(second.scenarioFile()), "copies");
            Check.equal("3.3333", loaded.entries().get(1).rows().get(0).averageWaiting(), "literal waiting");
            Check.unmodifiable(loaded.entries(), "entries");
            Check.equal(Fixtures.f01(2), s.loadScenario(first).scenario(), "scenario copy");
        }
    }

    private static void badRows() throws Exception {
        try (TempDir t = new TempDir()) {
            HistoryStore s = store(t);
            s.save(simulation(), T1);
            s.save(new ComparisonService(new SchedulerEngine()).compare(Fixtures.f07()), T2);
            String text = Files.readString(index(t));
            String unsafe = text.lines().skip(1).findFirst().orElseThrow()
                    .replace("scenarios/20261016-193000.csv", "../../x.csv");
            AtomicFileWriter.writeString(index(t), text + "garbage\r\na,b,c,d,e,f,g,h,i,j,k,l,m\r\n" + unsafe + "\r\n");
            Check.equal(2, s.load().entries().size(), "valid entries retained");
            Check.equal(List.of("3 history rows could not be read and were skipped. Details are in data/logs/app.log."),
                    s.load().warnings(), "warning");
            s.save(simulation(), T2.plusMinutes(1));
            Check.isTrue(Files.readString(t.resolve("history/history-index.backup-20261016-193000.csv"))
                    .contains("garbage"), "bad rows preserved");
            Check.isFalse(Files.readString(index(t)).contains("garbage"), "index cleaned");
        }
    }

    private static void missing() throws Exception {
        try (TempDir t = new TempDir()) {
            HistoryStore s = store(t);
            HistoryEntry e = s.save(simulation(), T1);
            Files.delete(e.scenarioFile());
            Check.isFalse(s.load().entries().get(0).scenarioFileExists(), "missing status");
            Check.equal("The scenario file for this entry is missing.", Check.throwsType(StorageException.class,
                    () -> s.loadScenario(e), "missing copy").userMessage(), "missing message");
        }
    }

    private static void badHeader() throws Exception {
        try (TempDir t = new TempDir()) {
            Files.createDirectories(t.resolve("history"));
            AtomicFileWriter.writeString(index(t), "foo,bar\r\n");
            HistoryStore s = store(t);
            Check.equal(List.of(), s.load().entries(), "empty after recovery");
            Check.equal("foo,bar\r\n", Files.readString(t.resolve(
                    "history/history-index.corrupt-20261016-193000.csv")), "original preserved");
            s.save(simulation(), T1);
            Check.equal(1, s.load().entries().size(), "fresh index");
        }
    }

    private static void delete() throws Exception {
        try (TempDir t = new TempDir()) {
            HistoryStore s = store(t);
            HistoryEntry first = s.save(simulation(), T1);
            HistoryEntry second = s.save(simulation(), T2);
            s.delete(first);
            Check.isFalse(Files.exists(first.scenarioFile()), "deleted copy");
            Check.equal(List.of(second.entryId()), s.load().entries().stream().map(HistoryEntry::entryId).toList(),
                    "other entry retained");
            AtomicFileWriter.writeString(index(t), Files.readString(index(t)) + "garbage\r\n");
            s.delete(second);
            Check.isTrue(Files.readString(t.resolve("history/history-index.backup-20261016-193000.csv"))
                    .contains("garbage"), "delete backup");
            Check.equal(List.of(), s.load().entries(), "empty");
        }
    }

    private static void knownFailure() throws Exception {
        try (TempDir t = new TempDir()) {
            store(t).save(simulation(), T1);
            String old = Files.readString(index(t));
            HistoryStore failing = store(t, (path, content) -> {
                if (path.getFileName().toString().equals("history-index.csv")) {
                    throw new StorageException("Injected before publication", null, true);
                }
                AtomicFileWriter.writeString(path, content);
            });
            StorageException failure = Check.throwsType(StorageException.class,
                    () -> failing.save(simulation(), T2), "index write fails");
            Check.isTrue(failure.targetKnownUnchanged(), "known unchanged");
            Check.equal(old, Files.readString(index(t)), "old index");
            Check.isFalse(Files.exists(t.resolve("history/scenarios/20261016-193512.csv")), "copy cleaned");
            Check.equal(1, failing.load().entries().size(), "old entry only");
            Check.isTrue(failing.load().savingEnabled(), "known failure remains retryable");
        }
    }

    private static void uncertainFailure() throws Exception {
        try (TempDir t = new TempDir()) {
            store(t).save(simulation(), T1);
            HistoryStore failing = store(t, (path, content) -> {
                AtomicFileWriter.writeString(path, content);
                if (path.getFileName().toString().equals("history-index.csv")) {
                    throw new StorageException("Injected after possible publication", null, false);
                }
            });
            StorageException failure = Check.throwsType(StorageException.class,
                    () -> failing.save(simulation(), T2), "uncertain write");
            Check.isTrue(failure.userMessage().contains("inspection/reload"), "inspection message");
            Check.isTrue(Files.exists(t.resolve("history/scenarios/20261016-193512.csv")), "copy retained");
            Check.isFalse(failing.load().savingEnabled(), "disabled");
            Check.throwsType(StorageException.class, () -> failing.save(simulation(), T2.plusMinutes(1)), "save refused");
        }
    }

    private static void cleanupFailure() throws Exception {
        try (TempDir t = new TempDir()) {
            store(t).save(simulation(), T1);
            Path copy = t.resolve("history/scenarios/20261016-193512.csv");
            HistoryStore failing = store(t, (path, content) -> {
                if (path.getFileName().toString().equals("history-index.csv")) {
                    try {
                        Files.delete(copy);
                        Files.createDirectory(copy);
                        AtomicFileWriter.writeString(copy.resolve("occupied"), "blocks cleanup");
                    } catch (java.io.IOException failure) {
                        throw new StorageException("Test setup failed", failure, true);
                    }
                    throw new StorageException("Injected before publication", null, true);
                }
                AtomicFileWriter.writeString(path, content);
            });
            StorageException failure = Check.throwsType(StorageException.class,
                    () -> failing.save(simulation(), T2), "cleanup fails");
            Check.isTrue(failure.userMessage().contains(copy.toString()), "orphan path reported");
            Check.equal(1, failure.getCause().getSuppressed().length, "cleanup suppressed");
        }
    }

    private static void oversized() throws Exception {
        try (TempDir t = new TempDir()) {
            store(t).save(simulation(), T1);
            String row = Files.readString(index(t)).lines().skip(1).findFirst().orElseThrow() + "\r\n";
            AtomicFileWriter.writeString(index(t), HistoryStore.HEADER + "\r\n" + row.repeat(40000));
            long size = Files.size(index(t));
            HistoryStore s = store(t);
            HistoryLoadResult loaded = s.load();
            Check.isFalse(loaded.savingEnabled(), "saving disabled");
            Check.equal(List.of(), loaded.entries(), "not loaded");
            Check.equal(List.of("History index is larger than 5 MiB and was not loaded. Move it elsewhere to start a new history."),
                    loaded.warnings(), "oversize warning");
            Check.throwsType(StorageException.class, () -> s.save(simulation(), T2), "save refused");
            Check.equal(size, Files.size(index(t)), "size unchanged");
        }
    }

    private static void badUtf8() throws Exception {
        try (TempDir t = new TempDir()) {
            Files.createDirectories(t.resolve("history"));
            Files.write(index(t), new byte[] {(byte) 0xc3, 0x28});
            HistoryLoadResult loaded = store(t).load();
            Check.equal(List.of(), loaded.entries(), "empty");
            Check.isTrue(loaded.savingEnabled(), "fresh history enabled");
            Check.isTrue(loaded.warnings().get(0).contains("history-index.corrupt-20261016-193000.csv"), "warning");
        }
    }

    private static void renameFailure() throws Exception {
        try (TempDir t = new TempDir()) {
            Files.createDirectories(t.resolve("history/history-index.corrupt-20261016-193000.csv"));
            byte[] original = {(byte) 0xc3, 0x28};
            Files.write(index(t), original);
            HistoryLoadResult loaded = store(t).load();
            Check.isFalse(loaded.savingEnabled(), "history unavailable");
            Check.equal(2L, Files.size(index(t)), "original size");
            Check.isTrue(java.util.Arrays.equals(original, Files.readAllBytes(index(t))), "original bytes");
        }
    }

    private static void partialComparison() throws Exception {
        try (TempDir t = new TempDir()) {
            HistoryStore s = store(t);
            s.save(new ComparisonService(new SchedulerEngine()).compare(Fixtures.f07()), T1);
            List<String> lines = Files.readAllLines(index(t), StandardCharsets.UTF_8);
            AtomicFileWriter.writeString(index(t), String.join("\r\n", lines.subList(0, 3)) + "\r\n");
            Check.equal(List.of(), s.load().entries(), "partial entry skipped");
            Check.equal(List.of("2 history rows could not be read and were skipped. Details are in data/logs/app.log."),
                    s.load().warnings(), "two skipped");
        }
    }

    private static void collision() throws Exception {
        try (TempDir t = new TempDir()) {
            HistoryStore s = store(t);
            Check.equal("20261016-193000", s.save(simulation(), T1).entryId(), "first");
            Check.equal("20261016-193000-2", s.save(simulation(), T1).entryId(), "suffix");
            try (Stream<Path> paths = Files.list(t.resolve("history/scenarios"))) {
                Check.equal(2L, paths.count(), "two copies");
            }
        }
    }

    private static void badTimestamp() throws Exception {
        try (TempDir t = new TempDir()) {
            HistoryStore s = store(t);
            s.save(simulation(), T1);
            AtomicFileWriter.writeString(index(t), Files.readString(index(t))
                    .replace("2026-10-16T19:30:00+03:00", "not-a-time"));
            Check.equal(List.of(), s.load().entries(), "bad timestamp skipped");
        }
    }

    private static void overlappingSaves() throws Exception {
        try (TempDir t = new TempDir()) {
            var publisherReady = new CountDownLatch(1);
            var releasePublisher = new CountDownLatch(1);
            var secondStarted = new CountDownLatch(1);
            HistoryStore first = store(t, (path, value) -> {
                if (path.equals(index(t))) {
                    publisherReady.countDown();
                    try {
                        if (!releasePublisher.await(10, TimeUnit.SECONDS)) { throw new AssertionError("test publisher timed out"); }
                    } catch (InterruptedException interrupted) {
                        Thread.currentThread().interrupt();
                        throw new AssertionError(interrupted);
                    }
                }
                AtomicFileWriter.writeString(path, value);
            });
            HistoryStore second = store(t);
            var workers = Executors.newFixedThreadPool(2);
            SimulationResult result = simulation();
            try {
                var savedFirst = workers.submit(() -> first.save(result, T1));
                Check.isTrue(publisherReady.await(10, TimeUnit.SECONDS), "first reached publication");
                var savedSecond = workers.submit(() -> {
                    secondStarted.countDown();
                    return second.save(result, T1);
                });
                Check.isTrue(secondStarted.await(10, TimeUnit.SECONDS), "second started");
                Check.throwsType(TimeoutException.class, () -> savedSecond.get(500, TimeUnit.MILLISECONDS),
                        "second cannot commit while the first holds the lock");
                releasePublisher.countDown();
                Check.equal("20261016-193000", savedFirst.get(10, TimeUnit.SECONDS).entryId(), "first ID");
                Check.equal("20261016-193000-2", savedSecond.get(10, TimeUnit.SECONDS).entryId(), "second ID");
                var entries = first.load().entries();
                Check.equal(2, entries.size(), "both entries survive reload");
                Check.isTrue(entries.stream().allMatch(HistoryEntry::scenarioFileExists), "both scenario copies survive");
            } finally {
                releasePublisher.countDown();
                workers.shutdownNow();
                Check.isTrue(workers.awaitTermination(10, TimeUnit.SECONDS), "history workers stopped");
            }
        }
    }

    private static void reread() throws Exception {
        try (TempDir t = new TempDir()) {
            HistoryStore first = store(t);
            HistoryStore second = store(t);
            first.load();
            second.save(simulation(), T1);
            first.save(simulation(), T2);
            Check.equal(2, second.load().entries().size(), "external addition retained");
        }
    }
}
