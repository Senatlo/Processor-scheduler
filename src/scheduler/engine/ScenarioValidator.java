package scheduler.engine;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import scheduler.model.Limits;
import scheduler.model.ProcessSpec;
import scheduler.model.ValidationError;
import scheduler.model.ValidationResult;

/**
 * The only class that parses raw text input and builds the DES-04 §7 validation messages (DES-02 §3.1). The rule
 * predicates come from {@link Limits}, so the GUI, the file loader and the record constructors apply the same rules.
 */
public final class ScenarioValidator {

    /** The DES-04 §7 message codes. */
    public enum Code {
        V_ID_EMPTY, V_ID_FORMAT, V_ID_DUP, V_ARR_EMPTY, V_ARR_RANGE, V_BUR_EMPTY, V_BUR_RANGE, V_QUANTUM, V_NAME,
        V_COUNT, V_EMPTY_RUN, V_SLICES;

        /** The code as written in DES-04 §7, for example {@code V-ID-EMPTY}. */
        public String id() {
            return name().replace('_', '-');
        }
    }

    /** DES-03 §8.2: values with more digits than this (after leading zeros) are out of range and never parsed. */
    private static final int MAX_SIGNIFICANT_DIGITS = 9;

    private static final String ID_RULE =
            "must be 1-" + Limits.MAX_ID_LENGTH + " characters using only letters, digits, '_' or '-'.";
    private static final String NAME_RULE = "must be 1-" + Limits.MAX_NAME_LENGTH
            + " characters with no control characters (such as line breaks or tabs).";
    private static final String ARRIVAL_RULE = "must be a whole number from 0 to " + Limits.MAX_ARRIVAL + ".";
    private static final String BURST_RULE =
            "must be a whole number from " + Limits.MIN_BURST + " to " + Limits.MAX_BURST + ".";
    private static final String QUANTUM_RULE =
            "must be a whole number from " + Limits.MIN_QUANTUM + " to " + Limits.MAX_QUANTUM + ".";

    private ScenarioValidator() {
    }

    /** FR-VAL-01: trims the text and returns the ID, or V-ID-EMPTY / V-ID-FORMAT. */
    public static ValidationResult<String> parseId(String raw) {
        String id = Objects.requireNonNull(raw, "raw").trim();
        if (id.isEmpty()) {
            return fail(ValidationError.FIELD_PROCESS_ID, Code.V_ID_EMPTY);
        }
        if (!Limits.isValidId(id)) {
            return fail(ValidationError.FIELD_PROCESS_ID, Code.V_ID_FORMAT);
        }
        return ValidationResult.success(id);
    }

    /** FR-VAL-03 and FR-VAL-10: returns the arrival time, or V-ARR-EMPTY / V-ARR-RANGE. */
    public static ValidationResult<Integer> parseArrival(String raw) {
        return parseWholeNumber(raw, 0, Limits.MAX_ARRIVAL, ValidationError.FIELD_ARRIVAL,
                Code.V_ARR_EMPTY, Code.V_ARR_RANGE);
    }

    /** FR-VAL-04: returns the burst time, or V-BUR-EMPTY / V-BUR-RANGE. */
    public static ValidationResult<Integer> parseBurst(String raw) {
        return parseWholeNumber(raw, Limits.MIN_BURST, Limits.MAX_BURST, ValidationError.FIELD_BURST,
                Code.V_BUR_EMPTY, Code.V_BUR_RANGE);
    }

    /** FR-VAL-05: returns the quantum, or V-QUANTUM (also for an empty value). */
    public static ValidationResult<Integer> parseQuantum(String raw) {
        return parseWholeNumber(raw, Limits.MIN_QUANTUM, Limits.MAX_QUANTUM, ValidationError.FIELD_QUANTUM,
                Code.V_QUANTUM, Code.V_QUANTUM);
    }

    /** FR-PM-07: trims the text; a blank name becomes "Untitled"; otherwise returns the name or V-NAME. */
    public static ValidationResult<String> parseName(String raw) {
        String name = Objects.requireNonNull(raw, "raw").trim();
        if (name.isEmpty()) {
            return ValidationResult.success(Limits.DEFAULT_NAME);
        }
        if (!Limits.isValidName(name)) {
            return fail(ValidationError.FIELD_NAME, Code.V_NAME);
        }
        return ValidationResult.success(name);
    }

    /**
     * Validates a whole process row and reports every problem at once (FR-VAL-07). Errors are ordered V-COUNT
     * (adds only), the ID error, the arrival error, then the burst error. {@code ignoreIndex} is the row being
     * edited, or −1 for an add.
     */
    public static ValidationResult<ProcessSpec> parseProcess(String id, String arrival, String burst,
                                                             List<ProcessSpec> existing, int ignoreIndex) {
        Objects.requireNonNull(existing, "existing");
        if (ignoreIndex < -1 || ignoreIndex >= existing.size()) {
            throw new IllegalArgumentException("ignoreIndex out of range: " + ignoreIndex);
        }
        List<ValidationError> errors = new ArrayList<>();
        if (ignoreIndex == -1 && existing.size() >= Limits.MAX_PROCESSES) {
            errors.add(error(ValidationError.FIELD_PROCESSES, Code.V_COUNT));
        }
        ValidationResult<String> idResult = parseId(id);
        errors.addAll(idResult.errors());
        if (idResult.ok() && isDuplicate(idResult.value(), existing, ignoreIndex)) {
            errors.add(new ValidationError(ValidationError.FIELD_PROCESS_ID, 0,
                    messageFor(Code.V_ID_DUP, idResult.value())));
        }
        ValidationResult<Integer> arrivalResult = parseArrival(arrival);
        errors.addAll(arrivalResult.errors());
        ValidationResult<Integer> burstResult = parseBurst(burst);
        errors.addAll(burstResult.errors());
        if (!errors.isEmpty()) {
            return ValidationResult.failure(errors);
        }
        return ValidationResult.success(new ProcessSpec(idResult.value(), arrivalResult.value(), burstResult.value()));
    }

    /**
     * The DES-04 §7 GUI message. V-ID-DUP takes the ID; V-SLICES takes the quantum and the slice count; the other
     * codes take no arguments.
     */
    public static String messageFor(Code code, Object... args) {
        Objects.requireNonNull(code, "code");
        requireArguments(code, args, code == Code.V_ID_DUP ? 1 : code == Code.V_SLICES ? 2 : 0);
        return switch (code) {
            case V_ID_EMPTY -> "Process ID is required.";
            case V_ID_FORMAT -> "Process ID " + ID_RULE;
            case V_ID_DUP -> "Process ID '" + args[0] + "' is already used (IDs are not case-sensitive).";
            case V_ARR_EMPTY -> "Arrival time is required.";
            case V_ARR_RANGE -> "Arrival time " + ARRIVAL_RULE;
            case V_BUR_EMPTY -> "Burst time is required.";
            case V_BUR_RANGE -> "Burst time " + BURST_RULE;
            case V_QUANTUM -> "Time quantum " + QUANTUM_RULE;
            case V_NAME -> "Scenario name " + NAME_RULE;
            case V_COUNT -> "A scenario can contain at most " + Limits.MAX_PROCESSES + " processes.";
            case V_EMPTY_RUN -> "Add at least one process before running a simulation.";
            case V_SLICES -> "Round Robin with quantum " + args[0] + " would create " + args[1]
                    + " execution slices; the limit is " + Limits.MAX_PROCESS_SLICES
                    + ". Increase the quantum or reduce burst times.";
        };
    }

    /**
     * The DES-04 §7 CSV form, prefixed with {@code Line n: }. The range codes take the raw value; V-ID-DUP takes the
     * value, the other line and the other ID. V-COUNT takes the process count and has no line prefix, so
     * {@code line} must be 0. V-EMPTY-RUN and V-SLICES have no CSV form.
     */
    public static String csvMessageFor(Code code, int line, Object... args) {
        Objects.requireNonNull(code, "code");
        if (code == Code.V_EMPTY_RUN || code == Code.V_SLICES) {
            throw new IllegalArgumentException(code.id() + " has no CSV form");
        }
        if (code == Code.V_COUNT) {
            if (line != 0) {
                throw new IllegalArgumentException("V-COUNT has no line prefix; pass line 0");
            }
            requireArguments(code, args, 1);
            return "The file contains " + args[0] + " processes; the maximum is " + Limits.MAX_PROCESSES + ".";
        }
        if (line < 1) {
            throw new IllegalArgumentException("A CSV message needs a line number >= 1");
        }
        requireArguments(code, args, csvArgumentCount(code));
        String body = switch (code) {
            case V_ID_EMPTY -> "process_id is empty.";
            case V_ID_FORMAT -> "process_id '" + args[0] + "' " + ID_RULE;
            case V_ID_DUP -> "process ID '" + args[0] + "' duplicates line " + args[1] + " ('" + args[2] + "').";
            case V_ARR_EMPTY -> "arrival_time is empty.";
            case V_ARR_RANGE -> "arrival_time '" + args[0] + "' " + ARRIVAL_RULE;
            case V_BUR_EMPTY -> "burst_time is empty.";
            case V_BUR_RANGE -> "burst_time '" + args[0] + "' " + BURST_RULE;
            case V_QUANTUM -> "quantum '" + args[0] + "' " + QUANTUM_RULE;
            case V_NAME -> "name " + NAME_RULE;
            default -> throw new IllegalArgumentException(code.id() + " has no CSV form");
        };
        return "Line " + line + ": " + body;
    }

    private static int csvArgumentCount(Code code) {
        return switch (code) {
            case V_ID_FORMAT, V_ARR_RANGE, V_BUR_RANGE, V_QUANTUM -> 1;
            case V_ID_DUP -> 3;
            default -> 0;
        };
    }

    private static ValidationResult<Integer> parseWholeNumber(String raw, int min, int max, String field,
                                                              Code emptyCode, Code rangeCode) {
        String text = Objects.requireNonNull(raw, "raw").trim();
        if (text.isEmpty()) {
            return fail(field, emptyCode);
        }
        Integer value = parseBounded(text, min, max);
        return value == null ? fail(field, rangeCode) : ValidationResult.success(value);
    }

    /**
     * DES-03 §8.2: the text must match {@code -?[0-9]+} with ASCII digits. Leading zeros are ignored; more than nine
     * significant digits are out of range and never reach {@link Integer#parseInt}, so parsing cannot overflow.
     * Returns null when the text is not a whole number inside {@code [min, max]}.
     */
    private static Integer parseBounded(String text, int min, int max) {
        int firstDigit = text.charAt(0) == '-' ? 1 : 0;
        if (firstDigit == text.length()) {
            return null;
        }
        for (int i = firstDigit; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c < '0' || c > '9') {
                return null;
            }
        }
        int start = firstDigit;
        while (start < text.length() - 1 && text.charAt(start) == '0') {
            start++;
        }
        if (text.length() - start > MAX_SIGNIFICANT_DIGITS) {
            return null;
        }
        int magnitude = Integer.parseInt(text.substring(start));
        int value = firstDigit == 1 ? -magnitude : magnitude;
        return value >= min && value <= max ? value : null;
    }

    private static boolean isDuplicate(String id, List<ProcessSpec> existing, int ignoreIndex) {
        for (int i = 0; i < existing.size(); i++) {
            if (i != ignoreIndex && existing.get(i).id().equalsIgnoreCase(id)) {
                return true;
            }
        }
        return false;
    }

    private static <T> ValidationResult<T> fail(String field, Code code) {
        return ValidationResult.failure(List.of(error(field, code)));
    }

    private static ValidationError error(String field, Code code) {
        return new ValidationError(field, 0, messageFor(code));
    }

    private static void requireArguments(Code code, Object[] args, int expected) {
        if (args == null || args.length != expected) {
            throw new IllegalArgumentException(code.id() + " needs " + expected + " message argument(s)");
        }
        for (Object arg : args) {
            Objects.requireNonNull(arg, "message argument");
        }
    }
}
