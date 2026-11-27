package scheduler.engine;

import java.util.List;

import scheduler.engine.ScenarioValidator.Code;
import scheduler.model.ProcessSpec;
import scheduler.model.ValidationError;
import scheduler.model.ValidationResult;
import scheduler.testing.Check;
import scheduler.testing.TestSuite;

/** TC-VAL-01…05 and 07 (QA-02 §5.2) and the supporting message checks of QA-02 §5.7. */
public final class ScenarioValidatorTest implements TestSuite {

    private static final String ID_EMPTY = "Process ID is required.";
    private static final String ID_FORMAT =
            "Process ID must be 1-16 characters using only letters, digits, '_' or '-'.";
    private static final String ARR_EMPTY = "Arrival time is required.";
    private static final String ARR_RANGE = "Arrival time must be a whole number from 0 to 10000.";
    private static final String BUR_EMPTY = "Burst time is required.";
    private static final String BUR_RANGE = "Burst time must be a whole number from 1 to 1000.";
    private static final String QUANTUM = "Time quantum must be a whole number from 1 to 1000.";
    private static final String NAME =
            "Scenario name must be 1-60 characters with no control characters (such as line breaks or tabs).";

    @Override
    public String name() {
        return "ScenarioValidatorTest";
    }

    @Override
    public List<Test> tests() {
        return List.of(
                new Test("TC-VAL-01 valid IDs are accepted after trimming", ScenarioValidatorTest::validIds),
                new Test("TC-VAL-01 empty and malformed IDs are rejected with the DES-04 section 7 text",
                        ScenarioValidatorTest::invalidIds),
                new Test("TC-VAL-02 IDs are unique case-insensitively; an edit may keep its own ID",
                        ScenarioValidatorTest::uniqueIds),
                new Test("TC-VAL-03 arrival 0..10000 accepted; other text rejected without an exception",
                        ScenarioValidatorTest::arrivals),
                new Test("TC-VAL-04 burst 1..1000 accepted; other values rejected", ScenarioValidatorTest::bursts),
                new Test("TC-VAL-05 quantum 1..1000 accepted; other values rejected", ScenarioValidatorTest::quanta),
                new Test("TC-VAL-07 names: empty becomes Untitled, 60 characters accepted, 61 and controls rejected",
                        ScenarioValidatorTest::names),
                new Test("UNIT validator: parseProcess reports every field error in field order",
                        ScenarioValidatorTest::allErrorsAtOnce),
                new Test("UNIT validator: parsing edges of DES-03 section 8.2 and trimming of names",
                        ScenarioValidatorTest::parsingEdges),
                new Test("UNIT validator: CSV message forms match the DES-04 section 7 examples",
                        ScenarioValidatorTest::csvForms),
                new Test("UNIT validator: V-SLICES, V-EMPTY-RUN and V-COUNT texts", ScenarioValidatorTest::otherTexts),
                new Test("UNIT validator: wrong message arguments are programming errors",
                        ScenarioValidatorTest::wrongArguments));
    }

    private static void validIds() {
        for (String id : List.of("P1", "job_7", "A-1", "ABCDEFGHIJKLMNOP")) {
            ValidationResult<String> result = ScenarioValidator.parseId(id);
            Check.isTrue(result.ok(), "accepts " + id);
            Check.equal(id, result.value(), "value of " + id);
        }
        Check.equal("P1", ScenarioValidator.parseId(" P1 ").value(), "' P1 ' is trimmed");
    }

    private static void invalidIds() {
        expectError(ScenarioValidator.parseId(""), ValidationError.FIELD_PROCESS_ID, ID_EMPTY, "empty ID");
        expectError(ScenarioValidator.parseId("   "), ValidationError.FIELD_PROCESS_ID, ID_EMPTY, "blank ID");
        for (String id : List.of("P 1", "P,1", "Ω1", "ABCDEFGHIJKLMNOPQ")) {
            expectError(ScenarioValidator.parseId(id), ValidationError.FIELD_PROCESS_ID, ID_FORMAT, "ID " + id);
        }
    }

    private static void uniqueIds() {
        List<ProcessSpec> existing = List.of(new ProcessSpec("P1", 0, 6), new ProcessSpec("P2", 1, 3));
        expectError(ScenarioValidator.parseProcess("p1", "0", "1", existing, -1), ValidationError.FIELD_PROCESS_ID,
                "Process ID 'p1' is already used (IDs are not case-sensitive).", "adding p1 when P1 exists");
        ValidationResult<ProcessSpec> keep = ScenarioValidator.parseProcess("P1", "0", "6", existing, 0);
        Check.isTrue(keep.ok(), "editing row 0 while keeping P1 is accepted");
        expectError(ScenarioValidator.parseProcess("P1", "1", "3", existing, 1), ValidationError.FIELD_PROCESS_ID,
                "Process ID 'P1' is already used (IDs are not case-sensitive).", "editing row 1 to P1");
    }

    private static void arrivals() {
        Check.equal(0, ScenarioValidator.parseArrival("0").value(), "arrival 0");
        Check.equal(10000, ScenarioValidator.parseArrival("10000").value(), "arrival 10000");
        Check.equal(7, ScenarioValidator.parseArrival("007").value(), "arrival 007");
        for (String raw : List.of("-1", "1.5", "abc", "10001", "2147483648", "99999999999999999999", "+5")) {
            expectError(ScenarioValidator.parseArrival(raw), ValidationError.FIELD_ARRIVAL, ARR_RANGE,
                    "arrival " + raw);
        }
        expectError(ScenarioValidator.parseArrival(""), ValidationError.FIELD_ARRIVAL, ARR_EMPTY, "empty arrival");
    }

    private static void bursts() {
        Check.equal(1, ScenarioValidator.parseBurst("1").value(), "burst 1");
        Check.equal(1000, ScenarioValidator.parseBurst("1000").value(), "burst 1000");
        for (String raw : List.of("0", "-3", "1001")) {
            expectError(ScenarioValidator.parseBurst(raw), ValidationError.FIELD_BURST, BUR_RANGE, "burst " + raw);
        }
        expectError(ScenarioValidator.parseBurst(""), ValidationError.FIELD_BURST, BUR_EMPTY, "empty burst");
    }

    private static void quanta() {
        Check.equal(1, ScenarioValidator.parseQuantum("1").value(), "quantum 1");
        Check.equal(1000, ScenarioValidator.parseQuantum("1000").value(), "quantum 1000");
        for (String raw : List.of("0", "1001", "x")) {
            expectError(ScenarioValidator.parseQuantum(raw), ValidationError.FIELD_QUANTUM, QUANTUM, "quantum " + raw);
        }
    }

    private static void names() {
        Check.equal("Untitled", ScenarioValidator.parseName("").value(), "an empty name becomes Untitled");
        String sixty = "a".repeat(60);
        Check.equal(sixty, ScenarioValidator.parseName(sixty).value(), "a 60-character name");
        for (String raw : List.of("a".repeat(61), "a\tb", "a\nb")) {
            expectError(ScenarioValidator.parseName(raw), ValidationError.FIELD_NAME, NAME, "name " + raw);
        }
    }

    private static void allErrorsAtOnce() {
        ValidationResult<ProcessSpec> result = ScenarioValidator.parseProcess("", "abc", "0", List.of(), -1);
        Check.isFalse(result.ok(), "the row is rejected");
        Check.equal(List.of(ID_EMPTY, ARR_RANGE, BUR_RANGE),
                result.errors().stream().map(ValidationError::message).toList(), "all three errors in field order");
        Check.equal(List.of(ValidationError.FIELD_PROCESS_ID, ValidationError.FIELD_ARRIVAL,
                        ValidationError.FIELD_BURST),
                result.errors().stream().map(ValidationError::field).toList(), "the fields of the errors");
    }

    private static void parsingEdges() {
        expectError(ScenarioValidator.parseArrival("1000000000"), ValidationError.FIELD_ARRIVAL, ARR_RANGE,
                "ten significant digits");
        Check.equal(0, ScenarioValidator.parseArrival("-0").value(), "-0 is accepted as 0");
        Check.equal(10000, ScenarioValidator.parseArrival("000000000000010000").value(),
                "leading zeros do not count as significant digits");
        expectError(ScenarioValidator.parseQuantum(""), ValidationError.FIELD_QUANTUM, QUANTUM, "empty quantum");
        Check.equal("Lab", ScenarioValidator.parseName("\tLab\n").value(),
                "control characters at the ends are trimmed");
    }

    private static void csvForms() {
        Check.equal("Line 4: process_id is empty.", ScenarioValidator.csvMessageFor(Code.V_ID_EMPTY, 4), "V-ID-EMPTY");
        Check.equal("Line 4: process_id 'P 1' must be 1-16 characters using only letters, digits, '_' or '-'.",
                ScenarioValidator.csvMessageFor(Code.V_ID_FORMAT, 4, "P 1"), "V-ID-FORMAT");
        Check.equal("Line 6: process ID 'p1' duplicates line 3 ('P1').",
                ScenarioValidator.csvMessageFor(Code.V_ID_DUP, 6, "p1", 3, "P1"), "V-ID-DUP");
        Check.equal("Line 5: arrival_time is empty.", ScenarioValidator.csvMessageFor(Code.V_ARR_EMPTY, 5),
                "V-ARR-EMPTY");
        Check.equal("Line 5: arrival_time 'abc' must be a whole number from 0 to 10000.",
                ScenarioValidator.csvMessageFor(Code.V_ARR_RANGE, 5, "abc"), "V-ARR-RANGE");
        Check.equal("Line 5: burst_time is empty.", ScenarioValidator.csvMessageFor(Code.V_BUR_EMPTY, 5),
                "V-BUR-EMPTY");
        Check.equal("Line 5: burst_time '0' must be a whole number from 1 to 1000.",
                ScenarioValidator.csvMessageFor(Code.V_BUR_RANGE, 5, "0"), "V-BUR-RANGE");
        Check.equal("Line 4: quantum '0' must be a whole number from 1 to 1000.",
                ScenarioValidator.csvMessageFor(Code.V_QUANTUM, 4, "0"), "V-QUANTUM");
        Check.equal("Line 3: name must be 1-60 characters with no control characters (such as line breaks or tabs).",
                ScenarioValidator.csvMessageFor(Code.V_NAME, 3), "V-NAME");
        Check.equal("The file contains 101 processes; the maximum is 100.",
                ScenarioValidator.csvMessageFor(Code.V_COUNT, 0, 101), "V-COUNT");
    }

    private static void otherTexts() {
        Check.equal("Round Robin with quantum 1 would create 10100 execution slices; the limit is 10000. "
                        + "Increase the quantum or reduce burst times.",
                ScenarioValidator.messageFor(Code.V_SLICES, 1, 10100), "V-SLICES");
        Check.equal("Add at least one process before running a simulation.",
                ScenarioValidator.messageFor(Code.V_EMPTY_RUN), "V-EMPTY-RUN");
        Check.equal("A scenario can contain at most 100 processes.", ScenarioValidator.messageFor(Code.V_COUNT),
                "V-COUNT");
        Check.equal("V-ID-EMPTY", Code.V_ID_EMPTY.id(), "code identifiers use DES-04 §7 spelling");
    }

    private static void wrongArguments() {
        Check.throwsType(IllegalArgumentException.class, () -> ScenarioValidator.messageFor(Code.V_ID_DUP),
                "V-ID-DUP without the ID");
        Check.throwsType(IllegalArgumentException.class, () -> ScenarioValidator.csvMessageFor(Code.V_SLICES, 1, 2, 3),
                "V-SLICES has no CSV form");
        Check.throwsType(IllegalArgumentException.class, () -> ScenarioValidator.csvMessageFor(Code.V_COUNT, 2, 101),
                "V-COUNT has no line prefix");
        Check.throwsType(IllegalArgumentException.class, () -> ScenarioValidator.csvMessageFor(Code.V_ID_EMPTY, 0),
                "a CSV message needs a line number");
        Check.throwsType(IllegalArgumentException.class,
                () -> ScenarioValidator.parseProcess("P1", "0", "1", List.of(), 0), "ignoreIndex out of range");
    }

    private static void expectError(ValidationResult<?> result, String field, String message, String what) {
        Check.isFalse(result.ok(), what + " is rejected");
        Check.equal(null, result.value(), what + " has no value");
        Check.equal(List.of(new ValidationError(field, 0, message)), result.errors(), what + " error");
    }
}
