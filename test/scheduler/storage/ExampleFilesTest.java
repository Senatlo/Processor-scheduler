package scheduler.storage;

import java.nio.file.Path;
import java.util.List;
import scheduler.model.ExampleWorkloads;
import scheduler.testing.Check;
import scheduler.testing.TestSuite;

/** Completes TC-EX-01 part 3 against the source-distribution examples. */
public final class ExampleFilesTest implements TestSuite {
    private static final List<String> FILES = List.of("textbook.csv", "convoy.csv", "idle-gaps.csv", "ties.csv",
            "rr-classroom.csv", "large-workload.csv", "increment-memory.csv");
    @Override public String name() { return "ExampleFilesTest"; }
    @Override public List<Test> tests() {
        return List.of(new Test("TC-EX-01 (part 3) all CSV files match the built-in examples", () -> {
            ScenarioFileStore store = new ScenarioFileStore();
            Check.equal(ExampleWorkloads.all().size(), FILES.size(), "one file per example");
            for (int i = 0; i < FILES.size(); i++) {
                Check.equal(ExampleWorkloads.all().get(i).scenario(),
                        store.load(Path.of("examples", FILES.get(i))).scenario(), FILES.get(i));
            }
        }));
    }

    /** Development command: saves EX-6 through the application's real file store, then tests its literals. */
    public static void main(String[] args) throws StorageException {
        new ScenarioFileStore().save(ExampleWorkloads.all().get(5).scenario(), Path.of("examples", FILES.get(5)));
    }
}
