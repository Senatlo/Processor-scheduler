package scheduler.controller;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import scheduler.model.ProcessSpec;
import scheduler.model.Scenario;
import scheduler.model.ValidationError;
import scheduler.model.ValidationResult;
import scheduler.testing.Check;
import scheduler.testing.TestSuite;

/** TC-PM-01, TC-PM-02 and TC-VAL-06 (QA-02 §5.2), plus supporting editor checks. */
public final class ScenarioEditorTest implements TestSuite {

    private static final ProcessSpec P1 = new ProcessSpec("P1", 0, 6);
    private static final ProcessSpec P2 = new ProcessSpec("P2", 1, 3);
    private static final ProcessSpec P3 = new ProcessSpec("P3", 2, 1);

    @Override
    public String name() {
        return "ScenarioEditorTest";
    }

    @Override
    public List<Test> tests() {
        return List.of(
                new Test("TC-PM-01 steps S1-S12 give the QA-02 lists, return values and dirty flags",
                        ScenarioEditorTest::stepsS1toS12),
                new Test("TC-PM-02 rejected add and update leave the list unchanged and notify nobody",
                        ScenarioEditorTest::rejectedEditsChangeNothing),
                new Test("TC-VAL-06 a 101st process is rejected with V-COUNT", ScenarioEditorTest::countLimit),
                new Test("UNIT editor: update in a full 100-process list succeeds (V-COUNT applies to adds only)",
                        ScenarioEditorTest::updateWhenFull),
                new Test("UNIT editor: listeners hear each effective change once", ScenarioEditorTest::listeners),
                new Test("UNIT editor: setName and setQuantum mark dirty only when the value changes",
                        ScenarioEditorTest::setterDirtyRule),
                new Test("UNIT editor: replaceWith loads a scenario; snapshot is an independent copy",
                        ScenarioEditorTest::replaceAndSnapshot),
                new Test("UNIT editor: invalid indices and quantum are programming errors",
                        ScenarioEditorTest::preconditions));
    }

    private static void stepsS1toS12() {
        ScenarioEditor editor = new ScenarioEditor();
        expectEmpty(editor, "S1");
        Check.isFalse(editor.isDirty(), "S1 dirty");

        addAll(editor, "S2");
        Check.equal(List.of(P1, P2, P3), editor.processes(), "S2 list");
        Check.isTrue(editor.isDirty(), "S2 dirty");

        Check.equal("P4", editor.suggestNextId(), "S3 suggestion");
        Check.equal(List.of(P1, P2, P3), editor.processes(), "S3 list unchanged");
        Check.isTrue(editor.isDirty(), "S3 dirty");

        Path path = Path.of("textbook.csv");
        editor.markSaved(path);
        Check.equal(List.of(P1, P2, P3), editor.processes(), "S4 list");
        Check.isFalse(editor.isDirty(), "S4 dirty");
        Check.equal(path, editor.file().orElse(null), "S4 file");

        Check.isTrue(editor.update(1, "P2", "1", "4").ok(), "S5 update ok");
        Check.equal(List.of(P1, new ProcessSpec("P2", 1, 4), P3), editor.processes(), "S5 list");
        Check.isTrue(editor.isDirty(), "S5 dirty");

        editor.delete(0, 2);
        Check.equal(List.of(new ProcessSpec("P2", 1, 4)), editor.processes(), "S6 list");
        Check.isTrue(editor.isDirty(), "S6 dirty");

        editor.reset();
        expectEmpty(editor, "S7");
        Check.isFalse(editor.isDirty(), "S7 dirty");

        addAll(editor, "S8");
        editor.markSaved(path);
        Check.equal(List.of(P1, P2, P3), editor.processes(), "S8 list");
        Check.isFalse(editor.isDirty(), "S8 dirty");

        Check.isTrue(editor.moveUp(2), "S9 return value");
        Check.equal(List.of(P1, P3, P2), editor.processes(), "S9 list");
        Check.isTrue(editor.isDirty(), "S9 dirty");

        Check.isFalse(editor.moveDown(2), "S10 moveDown(2) return value");
        Check.isFalse(editor.moveUp(0), "S10 moveUp(0) return value");
        Check.equal(List.of(P1, P3, P2), editor.processes(), "S10 list unchanged");
        Check.isTrue(editor.isDirty(), "S10 dirty");

        Check.isTrue(editor.moveDown(1), "S11 return value");
        Check.equal(List.of(P1, P2, P3), editor.processes(), "S11 list");
        Check.isTrue(editor.isDirty(), "S11 dirty");

        editor.delete(1);
        Check.equal(List.of(P1, P3), editor.processes(), "S12 list");
        Check.equal("P4", editor.suggestNextId(), "S12 suggestion (n=2 starts at P3, which is taken)");
        Check.isTrue(editor.isDirty(), "S12 dirty");
    }

    private static void rejectedEditsChangeNothing() {
        ScenarioEditor editor = new ScenarioEditor();
        Check.isTrue(editor.add("P1", "0", "6").ok(), "setup add P1");
        Check.isTrue(editor.add("P2", "1", "3").ok(), "setup add P2");
        List<ProcessSpec> before = editor.processes();
        int[] notifications = new int[1];
        editor.addChangeListener(() -> notifications[0]++);

        ValidationResult<ProcessSpec> add = editor.add("P3", "2", "0");
        Check.isFalse(add.ok(), "the add with burst 0 is rejected");
        Check.equal(List.of(new ValidationError(ValidationError.FIELD_BURST, 0,
                "Burst time must be a whole number from 1 to 1000.")), add.errors(), "add errors");
        Check.equal(before, editor.processes(), "the list after the rejected add");

        ValidationResult<ProcessSpec> update = editor.update(1, "P1", "1", "3");
        Check.isFalse(update.ok(), "the update to a duplicate ID is rejected");
        Check.equal(List.of(new ValidationError(ValidationError.FIELD_PROCESS_ID, 0,
                "Process ID 'P1' is already used (IDs are not case-sensitive).")), update.errors(), "update errors");
        Check.equal(before, editor.processes(), "the list after the rejected update");
        Check.equal(0, notifications[0], "no listener notification");
    }

    private static void countLimit() {
        ScenarioEditor editor = new ScenarioEditor();
        for (int k = 1; k <= 100; k++) {
            Check.isTrue(editor.add("P" + k, "0", "1").ok(), "setup add P" + k);
        }
        ValidationResult<ProcessSpec> result = editor.add("P101", "0", "1");
        Check.isFalse(result.ok(), "the 101st process is rejected");
        Check.equal(List.of(new ValidationError(ValidationError.FIELD_PROCESSES, 0,
                "A scenario can contain at most 100 processes.")), result.errors(), "V-COUNT error");
        Check.equal(100, editor.processes().size(), "the list size stays 100");
    }

    private static void updateWhenFull() {
        ScenarioEditor editor = new ScenarioEditor();
        for (int k = 1; k <= 100; k++) {
            Check.isTrue(editor.add("P" + k, "0", "1").ok(), "setup add P" + k);
        }
        Check.isTrue(editor.update(99, "P100", "5", "2").ok(), "updating the last row is accepted");
        Check.equal(new ProcessSpec("P100", 5, 2), editor.processes().get(99), "the updated row");
        Check.equal(100, editor.processes().size(), "the list size stays 100");
    }

    private static void listeners() {
        ScenarioEditor editor = new ScenarioEditor();
        int[] count = new int[1];
        editor.addChangeListener(() -> count[0]++);
        editor.add("P1", "0", "6");
        editor.setQuantum(2);
        editor.setQuantum(3);
        editor.setName("Untitled");
        editor.setName("Lab");
        editor.moveUp(0);
        editor.delete();
        Check.equal(3, count[0], "add, setQuantum(3) and setName(Lab) are the only effective changes");
    }

    private static void setterDirtyRule() {
        ScenarioEditor editor = new ScenarioEditor();
        editor.setQuantum(2);
        Check.isFalse(editor.isDirty(), "an unchanged quantum keeps the editor clean");
        Check.equal(List.of(), editor.setName("  Untitled  "), "the trimmed unchanged name is accepted");
        Check.isFalse(editor.isDirty(), "an unchanged name keeps the editor clean");
        List<ValidationError> errors = editor.setName("a\tb");
        Check.equal(1, errors.size(), "an invalid name is reported");
        Check.equal("Untitled", editor.name(), "an invalid name is not applied");
        Check.isFalse(editor.isDirty(), "a rejected name keeps the editor clean");
        editor.setQuantum(5);
        Check.equal(5, editor.quantum(), "the new quantum");
        Check.isTrue(editor.isDirty(), "a changed quantum marks the editor dirty");
    }

    private static void replaceAndSnapshot() {
        ScenarioEditor editor = new ScenarioEditor();
        editor.add("Q1", "0", "1");
        Scenario loaded = new Scenario("Textbook example", List.of(P1, P2, P3), 2);
        Path file = Path.of("ex1-textbook.csv");
        editor.replaceWith(loaded, file);
        Check.equal(List.of(P1, P2, P3), editor.processes(), "the loaded list");
        Check.equal("Textbook example", editor.name(), "the loaded name");
        Check.equal(file, editor.file().orElse(null), "the loaded file");
        Check.isFalse(editor.isDirty(), "loading clears dirty");
        editor.replaceWith(loaded, null);
        Check.isTrue(editor.file().isEmpty(), "an example or history entry has no file");

        Scenario snapshot = editor.snapshot();
        editor.add("P4", "3", "2");
        Check.equal(List.of(P1, P2, P3), snapshot.processes(), "the snapshot does not follow later edits");
        Check.unmodifiable(snapshot.processes(), "snapshot processes");
        Check.unmodifiable(editor.processes(), "editor processes view");
    }

    private static void preconditions() {
        ScenarioEditor editor = new ScenarioEditor();
        editor.add("P1", "0", "6");
        Check.throwsType(IllegalArgumentException.class, () -> editor.update(5, "P9", "0", "1"), "update(5)");
        Check.throwsType(IllegalArgumentException.class, () -> editor.delete(0, 3), "delete with index 3");
        Check.equal(List.of(P1), editor.processes(), "a rejected delete removes nothing");
        Check.throwsType(IllegalArgumentException.class, () -> editor.moveUp(-1), "moveUp(-1)");
        Check.throwsType(IllegalArgumentException.class, () -> editor.setQuantum(0), "setQuantum(0)");
    }

    private static void addAll(ScenarioEditor editor, String step) {
        List<ValidationResult<ProcessSpec>> results = new ArrayList<>();
        results.add(editor.add("P1", "0", "6"));
        results.add(editor.add("P2", "1", "3"));
        results.add(editor.add("P3", "2", "1"));
        Check.isTrue(results.stream().allMatch(ValidationResult::ok), step + " each add ok");
    }

    private static void expectEmpty(ScenarioEditor editor, String step) {
        Check.equal(List.of(), editor.processes(), step + " list");
        Check.equal("Untitled", editor.name(), step + " name");
        Check.equal(2, editor.quantum(), step + " quantum");
        Check.isTrue(editor.file().isEmpty(), step + " no file");
    }
}
