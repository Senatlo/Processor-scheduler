package scheduler.storage;

import java.io.IOException;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.stream.Stream;
import scheduler.model.ArithmeticLesson;
import scheduler.model.CpuLessonSnapshot.Operation;
import scheduler.model.ProcessSpec;
import scheduler.model.Scenario;
import scheduler.model.ValidationError;
import scheduler.testing.Check;
import scheduler.testing.TempDir;
import scheduler.testing.TestSuite;

/** Literal QA-02 storage cases and deterministic publication-failure checks. */
public final class FoundationalStorageTest implements TestSuite {
    private static final String HEADER = "process_id,arrival_time,burst_time";
    private static final String F01 = "# cpu-scheduling-simulator scenario\r\n# format_version=1\r\n"
            + "# name=Textbook example\r\n# quantum=2\r\n" + HEADER + "\r\nP1,0,6\r\nP2,1,3\r\nP3,2,1\r\n";

    @Override public String name() { return "FoundationalStorageTest"; }
    @Override public List<Test> tests() {
        List<Test> tests = new ArrayList<>();
        tests.add(new Test("TC-CSV-01 dialect examples and 200 generated round trips", this::codec));
        tests.add(new Test("TC-FILE-01 exact F-01 bytes and F-04 input-order round trip", this::roundTrip));
        tests.add(new Test("TC-CPU-07 arithmetic CSV round trip and malformed metadata", this::arithmeticRoundTrip));
        tests.add(new Test("TC-FILE-02 plain CSV fallback name and default quantum warning", this::plain));
        tests.add(new Test("TC-FILE-03 BOM, LF and unknown metadata warning", this::bom));
        addMalformed(tests);
        tests.add(new Test("TC-FILE-05 oversized and invalid UTF-8 inputs", this::loadGuards));
        tests.add(new Test("TC-FILE-06 directory, missing parent and partial-write recovery", this::writeFailures));
        tests.add(new Test("TC-FILE-06 atomic rejection and uncertain move failure", this::moveFailures));
        tests.add(new Test("TC-FILE-06 cleanup failure retains primary cause and leftover path", this::cleanupFailure));
        tests.add(new Test("TC-FILE-08 empty scenario metadata and warning", this::empty));
        tests.add(new Test("TC-LOG-01 log format, rollover and failure isolation", this::logging));
        tests.add(new Test("UNIT storage: data directories are lazy and property controlled", this::directories));
        tests.add(new Test("UNIT scenario CSV: fallback removes Unicode controls and preserves 60 code points",
                this::fallbackNames));
        return List.copyOf(tests);
    }

    private void codec() throws Exception {
        Check.equal(List.of("a", "b", "c"), CsvCodec.parseLine("a,b,c"), "plain");
        Check.equal(List.of("a", "b"), CsvCodec.parseLine(" a , b "), "trim");
        Check.equal(List.of("x,y", "z"), CsvCodec.parseLine("\"x,y\",z"), "quoted comma");
        Check.equal(List.of("he said \"hi\"", "1"), CsvCodec.parseLine("\"he said \"\"hi\"\"\",1"), "escaped quote");
        Check.equal(List.of(""), CsvCodec.parseLine(""), "empty");
        Check.equal(List.of("a", ""), CsvCodec.parseLine("a,"), "trailing empty");
        Check.throwsType(CsvFormatException.class, () -> CsvCodec.parseLine("\"P1,0,6"), "unterminated");
        Check.equal("\"Convoy, demo\",x", CsvCodec.formatRow(List.of("Convoy, demo", "x")), "format");
        Random random = new Random(20261016L);
        String alphabet = " ab,\"XYZ01_";
        for (int i = 0; i < 200; i++) {
            List<String> fields = new ArrayList<>();
            for (int f = 0; f < 1 + random.nextInt(8); f++) {
                StringBuilder value = new StringBuilder();
                for (int c = random.nextInt(20); c > 0; c--) {
                    value.append(alphabet.charAt(random.nextInt(alphabet.length())));
                }
                fields.add(value.toString());
            }
            Check.equal(fields, CsvCodec.parseLine(CsvCodec.formatRow(fields)), "round trip " + i);
        }
    }

    private static Scenario baseline() {
        return new Scenario("Textbook example", List.of(new ProcessSpec("P1", 0, 6),
                new ProcessSpec("P2", 1, 3), new ProcessSpec("P3", 2, 1)), 2);
    }

    private void arithmeticRoundTrip() throws Exception {
        Scenario scenario = new Scenario("Arithmetic lesson",
                List.of(new ProcessSpec("P1", 0, 3, new ArithmeticLesson(Operation.SUB, 7, 12))), 2);
        String expected = "# cpu-scheduling-simulator scenario\r\n# format_version=1\r\n"
                + "# name=Arithmetic lesson\r\n# quantum=2\r\n# arithmetic.P1=SUB,7,12\r\n"
                + HEADER + "\r\nP1,0,3\r\n";
        Check.equal(expected, ScenarioCsvFormat.serialize(scenario), "literal arithmetic CSV");
        Check.equal(scenario, ScenarioCsvFormat.parse(expected.replace("arithmetic.P1", "arithmetic.p1"), "unused")
                .scenario(), "arithmetic metadata matches its process case-insensitively");
        for (String malformed : List.of(expected.replace("SUB,7,12", "MULTIPLY,7,12"),
                expected.replace("SUB,7,12", "SUB,7,10000"), expected.replace("SUB,7,12", "SUB,7,"),
                expected.replace("arithmetic.P1", "arithmetic.P2"), expected.replace("P1,0,3", "P1,0,4"),
                expected.replace(HEADER, "# arithmetic.p1=ADD,7,12\r\n" + HEADER))) {
            Check.throwsType(ScenarioFormatException.class, () -> ScenarioCsvFormat.parse(malformed, "unused"),
                    "malformed arithmetic metadata");
        }
    }
    private void roundTrip() throws Exception {
        Check.equal(F01, ScenarioCsvFormat.serialize(baseline()), "literal serialized F-01");
        Check.equal(baseline(), ScenarioCsvFormat.parse(F01, "fallback").scenario(), "pure round trip");
        Scenario ordered = new Scenario("F-04", List.of(new ProcessSpec("X", 0, 5),
                new ProcessSpec("Z", 2, 2), new ProcessSpec("Y", 1, 2)), 2);
        Check.equal(ordered, ScenarioCsvFormat.parse(ScenarioCsvFormat.serialize(ordered), "unused").scenario(), "F-04");
        try (TempDir directory = new TempDir()) {
            Path target = directory.resolve("scenario.csv");
            ScenarioFileStore store = new ScenarioFileStore();
            store.save(baseline(), target);
            Check.equal(F01, Files.readString(target, StandardCharsets.UTF_8), "disk bytes");
            Check.equal(baseline(), store.load(target).scenario(), "integration round trip");
            Check.isFalse(Files.readAllBytes(target)[0] == (byte) 0xEF, "no BOM");
            noTemporaryFiles(directory.path());
        }
    }
    private void plain() throws Exception {
        ScenarioLoadResult result = ScenarioCsvFormat.parse(HEADER + "\nA,0,4\nB,0,4\nC,0,2", "ties");
        Check.equal("ties", result.scenario().name(), "fallback name");
        Check.equal(2, result.scenario().quantum(), "default quantum");
        Check.equal(List.of(new ProcessSpec("A", 0, 4), new ProcessSpec("B", 0, 4),
                new ProcessSpec("C", 0, 2)), result.scenario().processes(), "processes");
        Check.equal(List.of("No quantum setting found; using the default quantum 2."), result.warnings(), "warning");
    }
    private void bom() throws Exception {
        String input = "\uFEFF# cpu-scheduling-simulator scenario\n# author=X\n# format_version=1\n"
                + "# name=Textbook example\n# quantum=2\n\n" + HEADER + "\nP1,0,6\nP2,1,3\nP3,2,1\n\n";
        ScenarioLoadResult result = ScenarioCsvFormat.parse(input, "unused");
        Check.equal(baseline(), result.scenario(), "BOM and LF");
        Check.equal(List.of("Line 2: unknown setting 'author' ignored."), result.warnings(), "one warning");
    }

    private void addMalformed(List<Test> tests) {
        malformed(tests, "M1", "id,arrival,burst\nP1,0,6", "Line 1: expected header 'process_id,arrival_time,burst_time'.");
        malformed(tests, "M2", HEADER + "\nP1,0",
                "Line 2: expected 3 values (process_id, arrival_time, burst_time) but found 2.");
        malformed(tests, "M3", HEADER + "\nP1,abc,6",
                "Line 2: arrival_time 'abc' must be a whole number from 0 to 10000.");
        malformed(tests, "M4", HEADER + "\nP1,0,1001",
                "Line 2: burst_time '1001' must be a whole number from 1 to 1000.");
        malformed(tests, "M5", HEADER + "\nP1,0,6\np1,1,3",
                "Line 3: process ID 'p1' duplicates line 2 ('P1').");
        malformed(tests, "M6", HEADER + "\nP 1,0,6\nP2,-1,0",
                "Line 2: process_id 'P 1' must be 1-16 characters using only letters, digits, '_' or '-'.",
                "Line 3: arrival_time '-1' must be a whole number from 0 to 10000.",
                "Line 3: burst_time '0' must be a whole number from 1 to 1000.");
        StringBuilder rows = new StringBuilder(HEADER);
        for (int i = 1; i <= 101; i++) { rows.append("\nP").append(i).append(",0,1"); }
        malformed(tests, "M7", rows.toString(), "The file contains 101 processes; the maximum is 100.");
        malformed(tests, "M8", "# format_version=2\n" + HEADER,
                "Unsupported format_version '2'; this application reads version 1.");
        malformed(tests, "M9", "# quantum=0\n" + HEADER + "\nP1,0,6",
                "Line 1: quantum '0' must be a whole number from 1 to 1000.");
        malformed(tests, "M10", "# quantum=2\n# quantum=2\n" + HEADER,
                "Line 2: setting 'quantum' appears more than once.");
        malformed(tests, "M11", "# just a comment",
                "The file has no header line 'process_id,arrival_time,burst_time'.");
        malformed(tests, "M12", HEADER + "\n\"P1,0,6", "Line 2: unterminated quoted value.");
        malformed(tests, "M13", HEADER + "\nP1,99999999999999999999,6",
                "Line 2: arrival_time '99999999999999999999' must be a whole number from 0 to 10000.");
    }
    private void malformed(List<Test> tests, String id, String input, String... expected) {
        tests.add(new Test("TC-FILE-04 " + id + " exact malformed-file errors", () -> {
            ScenarioFormatException failure = Check.throwsType(ScenarioFormatException.class,
                    () -> ScenarioCsvFormat.parse(input, "test"), id);
            Check.equal(List.of(expected), failure.errors().stream().map(ValidationError::message).toList(), id);
        }));
    }

    private void loadGuards() throws Exception {
        try (TempDir directory = new TempDir()) {
            Path large = directory.resolve("large.csv");
            Files.write(large, new byte[1_048_577]);
            ScenarioFileStore store = new ScenarioFileStore();
            ScenarioFormatException size = Check.throwsType(ScenarioFormatException.class,
                    () -> store.load(large), "size guard");
            Check.equal("The file is larger than 1 MiB and was not opened.", size.getMessage(), "size message");
            Path invalid = directory.resolve("invalid.csv");
            Files.write(invalid, new byte[]{(byte) 0xC3, 0x28});
            ScenarioFormatException utf = Check.throwsType(ScenarioFormatException.class,
                    () -> store.load(invalid), "UTF-8 guard");
            Check.equal("The file is not valid UTF-8 text.", utf.getMessage(), "UTF-8 message");
            Check.equal(0, utf.errors().get(0).line(), "file error line");
        }
    }
    private void writeFailures() throws Exception {
        try (TempDir directory = new TempDir()) {
            Check.throwsType(StorageException.class,
                    () -> AtomicFileWriter.writeString(directory.path(), "new"), "directory target");
            Check.throwsType(StorageException.class,
                    () -> AtomicFileWriter.writeString(directory.resolve("missing/new.csv"), "new"), "parent missing");
            Path target = directory.resolve("old.csv");
            Files.writeString(target, "old", StandardCharsets.UTF_8);
            StorageException failure = Check.throwsType(StorageException.class, () -> AtomicFileWriter.write(target,
                    writer -> { writer.write("partial"); throw new IOException("write failed"); }), "partial write");
            Check.equal("old", Files.readString(target), "target preserved");
            Check.isTrue(failure.targetKnownUnchanged(), "pre-move known unchanged");
            Check.equal("write failed", failure.getCause().getMessage(), "original cause");
            IllegalStateException unchecked = new IllegalStateException("callback failed");
            StorageException runtimeFailure = Check.throwsType(StorageException.class,
                    () -> AtomicFileWriter.write(target, writer -> { writer.write("partial"); throw unchecked; }),
                    "unchecked callback failure");
            Check.same(unchecked, runtimeFailure.getCause(), "runtime cause retained");
            Check.isTrue(runtimeFailure.targetKnownUnchanged(), "runtime callback precedes publication");
            Check.equal("old", Files.readString(target), "runtime callback target preserved");
            noTemporaryFiles(directory.path());
        }
    }
    private void moveFailures() throws Exception {
        for (int kind = 0; kind < 3; kind++) {
            try (TempDir directory = new TempDir()) {
                Path target = directory.resolve("old.csv");
                Files.writeString(target, "old", StandardCharsets.UTF_8);
                IOException injected = kind == 0 ? new AtomicMoveNotSupportedException("temp", "target", "rejected")
                        : kind == 1 ? new FileAlreadyExistsException("target") : new IOException("provider failed");
                FailingOperations operations = new FailingOperations(injected, false);
                StorageException failure = Check.throwsType(StorageException.class,
                        () -> AtomicFileWriter.write(target, writer -> writer.write("new"), operations), "move");
                Check.same(injected, failure.getCause(), "primary cause");
                Check.equal(kind < 2, failure.targetKnownUnchanged(), "bounded guarantee");
                Check.equal(1, operations.moves, "one atomic attempt");
                Check.equal(1, operations.deletes, "one temp cleanup");
                Check.equal("old", Files.readString(target), "injected failed move preserved bytes");
                if (kind == 2) { Check.isFalse(failure.userMessage().contains("did not replace"), "no false guarantee"); }
                noTemporaryFiles(directory.path());
            }
        }
    }
    private void cleanupFailure() throws Exception {
        try (TempDir directory = new TempDir()) {
            Path target = directory.resolve("old.csv");
            Files.writeString(target, "old", StandardCharsets.UTF_8);
            FailingOperations operations = new FailingOperations(new IOException("not reached"), true);
            IOException primary = new IOException("partial write failed");
            StorageException failure = Check.throwsType(StorageException.class, () -> AtomicFileWriter.write(target,
                    writer -> { writer.write("partial"); throw primary; }, operations), "cleanup failure");
            Check.same(primary, failure.getCause(), "primary retained");
            Check.equal(1, failure.getSuppressed().length, "cleanup suppressed");
            Check.equal(0, operations.moves, "no move");
            Check.isTrue(failure.userMessage().contains(operations.deleted.toString()), "leftover path reported");
            Check.isTrue(Files.exists(operations.deleted), "leftover exists");
            Check.equal("old", Files.readString(target), "target intact");
        }
    }
    private static final class FailingOperations implements AtomicFileWriter.FileOperations {
        private final IOException moveFailure;
        private final boolean cleanupFailure;
        private int moves;
        private int deletes;
        private Path deleted;
        FailingOperations(IOException moveFailure, boolean cleanupFailure) {
            this.moveFailure = moveFailure; this.cleanupFailure = cleanupFailure;
        }
        @Override public void move(Path temporary, Path target) throws IOException {
            moves++; throw moveFailure;
        }
        @Override public void delete(Path temporary) throws IOException {
            deletes++; deleted = temporary;
            Check.isTrue(temporary.getFileName().toString().endsWith(".tmp"), "only temp deleted");
            if (cleanupFailure) { throw new IOException("cleanup failed"); }
            Files.deleteIfExists(temporary);
        }
    }
    private void empty() throws Exception {
        Scenario empty = new Scenario("Empty", List.of(), 2);
        String text = ScenarioCsvFormat.serialize(empty);
        Check.equal("# cpu-scheduling-simulator scenario\r\n# format_version=1\r\n# name=Empty\r\n"
                + "# quantum=2\r\n" + HEADER + "\r\n", text, "empty layout");
        ScenarioLoadResult result = ScenarioCsvFormat.parse(text, "unused");
        Check.equal(empty, result.scenario(), "empty round trip");
        Check.equal(List.of("The file contains no processes."), result.warnings(), "empty warning");
    }
    private void logging() throws Exception {
        try (TempDir directory = new TempDir()) {
            Clock clock = Clock.fixed(Instant.parse("2026-10-16T16:30:00.123Z"), ZoneOffset.ofHours(3));
            Path logs = directory.resolve("logs");
            AppLog log = new AppLog(logs, AtomicFileWriter::writeString, clock);
            log.warn("storage", "example warning");
            Check.equal("2026-10-16T19:30:00.123+03:00 WARN  storage example warning\r\n",
                    Files.readString(logs.resolve("app.log")), "literal log line");
            String old = "x".repeat(1_048_576);
            Files.writeString(logs.resolve("app.log"), old, StandardCharsets.UTF_8);
            log.info("storage", "rolled over");
            Check.equal(old, Files.readString(logs.resolve("app.log.1")), "old generation");
            Check.equal("2026-10-16T19:30:00.123+03:00 INFO  storage rolled over\r\n",
                    Files.readString(logs.resolve("app.log")), "new generation");
            Files.writeString(logs.resolve("app.log"), old, StandardCharsets.UTF_8);
            int[] writes = {0};
            AppLog rejected = new AppLog(logs, (path, text) -> {
                writes[0]++;
                throw new StorageException("atomic rejected", new IOException("rejected"), true);
            }, clock);
            ByteArrayOutputStream captured = new ByteArrayOutputStream();
            PrintStream oldError = System.err;
            try (PrintStream errorStream = new PrintStream(captured, true, StandardCharsets.UTF_8)) {
                System.setErr(errorStream);
                rejected.info("storage", "failure");
                rejected.info("storage", "failure again");
            } finally { System.setErr(oldError); }
            Check.equal(2, writes[0], "one rollover publication per append, no non-atomic retry");
            Check.equal(1L, captured.toString(StandardCharsets.UTF_8).lines().count(), "report once");
            Check.equal(old, Files.readString(logs.resolve("app.log")), "active not truncated");
            int[] publishCount = {0};
            AppLog secondRejected = new AppLog(logs, (path, text) -> {
                publishCount[0]++;
                if (path.getFileName().toString().equals("app.log")) {
                    throw new StorageException("new generation rejected", new IOException("rejected"), true);
                }
                AtomicFileWriter.writeString(path, text);
            }, clock);
            secondRejected.info("storage", "reject active generation");
            Check.equal(2, publishCount[0], "backup succeeds then active publication fails");
            Check.equal(old, Files.readString(logs.resolve("app.log")), "active intact after second write rejection");
            Check.equal(old, Files.readString(logs.resolve("app.log.1")), "backup retained after second rejection");
            Path file = directory.resolve("file");
            Files.writeString(file, "unchanged");
            new AppLog(file).warn("storage", "does not escape");
            Check.equal("unchanged", Files.readString(file), "unavailable logging isolation");
            noTemporaryFiles(directory.path());
        }
    }
    private void fallbackNames() throws Exception {
        String emoji = new String(Character.toChars(0x1F600));
        String fallback = "\u0085" + emoji.repeat(65) + "\u0001";
        ScenarioLoadResult result = ScenarioCsvFormat.parse(HEADER, fallback);
        Check.equal(emoji.repeat(60), result.scenario().name(), "60 Unicode code points without control chars");
        Check.equal("Untitled", ScenarioCsvFormat.parse(HEADER, "\u0085\u0001").scenario().name(), "all controls");
    }
    private void directories() throws Exception {
        try (TempDir directory = new TempDir()) {
            DataDirectory data = new DataDirectory(directory.resolve("data"));
            Check.isFalse(Files.exists(data.root()), "lazy root");
            data.ensure(data.scenarios());
            Check.isTrue(Files.isDirectory(data.scenarios()), "created on demand");
            Check.isFalse(Files.exists(data.history()), "history remains lazy");
            String old = System.getProperty("cpusim.dataDir");
            try {
                System.setProperty("cpusim.dataDir", directory.resolve("override").toString());
                Check.equal(directory.resolve("override").toAbsolutePath(), DataDirectory.resolve().root(), "property");
            } finally {
                if (old == null) { System.clearProperty("cpusim.dataDir"); }
                else { System.setProperty("cpusim.dataDir", old); }
            }
        }
    }
    private static void noTemporaryFiles(Path root) throws IOException {
        try (Stream<Path> paths = Files.walk(root)) {
            Check.isFalse(paths.anyMatch(path -> path.getFileName().toString().endsWith(".tmp")), "no residual temp");
        }
    }
}
