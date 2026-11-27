package scheduler.storage;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import scheduler.engine.ScenarioValidator;
import scheduler.engine.ScenarioValidator.Code;
import scheduler.model.ArithmeticLesson;
import scheduler.model.CpuLessonSnapshot.Operation;
import scheduler.model.Limits;
import scheduler.model.ProcessSpec;
import scheduler.model.Scenario;
import scheduler.model.ValidationError;
import scheduler.model.ValidationResult;

/** Pure all-or-nothing scenario format implementation (DES-05 section 3). */
public final class ScenarioCsvFormat {
    private static final List<String> HEADER = List.of("process_id", "arrival_time", "burst_time");
    private static final String ARITHMETIC = "arithmetic.";
    private ScenarioCsvFormat() { }

    public static String serialize(Scenario scenario) {
        StringBuilder out = new StringBuilder("# cpu-scheduling-simulator scenario\r\n# format_version=1\r\n");
        out.append("# name=").append(scenario.name()).append("\r\n# quantum=").append(scenario.quantum());
        for (ProcessSpec process : scenario.processes()) {
            ArithmeticLesson lesson = process.arithmetic();
            if (lesson != null) {
                out.append("\r\n# ").append(ARITHMETIC).append(process.id()).append('=')
                        .append(lesson.operation()).append(',').append(lesson.first()).append(',').append(lesson.second());
            }
        }
        out.append("\r\n").append(String.join(",", HEADER)).append("\r\n");
        for (ProcessSpec process : scenario.processes()) {
            out.append(CsvCodec.formatRow(List.of(process.id(), Integer.toString(process.arrivalTime()),
                    Integer.toString(process.burstTime())))).append("\r\n");
        }
        return out.toString();
    }

    public static ScenarioLoadResult parse(String text, String fallbackName) throws ScenarioFormatException {
        if (text.startsWith("\uFEFF")) { text = text.substring(1); }
        String[] lines = text.split("\r\n|\r|\n", -1);
        List<ValidationError> errors = new ArrayList<>();
        List<String> warnings = new ArrayList<>();
        Map<String, String> settings = new LinkedHashMap<>();
        Map<String, Integer> settingLines = new HashMap<>();
        List<ProcessSpec> processes = new ArrayList<>();
        Map<String, Integer> idLines = new HashMap<>();
        Map<String, String> originalIds = new HashMap<>();
        Set<String> seenKeys = new HashSet<>();
        boolean header = false;
        int count = 0;
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i].trim();
            int number = i + 1;
            if (line.isEmpty()) { continue; }
            if (line.startsWith("#")) {
                if (!header) { metadata(line, number, settings, settingLines, seenKeys, errors, warnings); }
                continue;
            }
            List<String> fields;
            try { fields = CsvCodec.parseLine(lines[i]); }
            catch (CsvFormatException e) {
                if (!header) { throw failure(number, "expected header 'process_id,arrival_time,burst_time'."); }
                errors.add(error(number, e.getMessage() + ".")); count++; continue;
            }
            if (!header) {
                if (!fields.stream().map(s -> s.trim().toLowerCase(Locale.ROOT)).toList().equals(HEADER)) {
                    throw failure(number, "expected header 'process_id,arrival_time,burst_time'.");
                }
                header = true; continue;
            }
            count++;
            if (fields.size() != 3) {
                errors.add(error(number, "expected 3 values (process_id, arrival_time, burst_time) but found "
                        + fields.size() + ".")); continue;
            }
            parseRow(fields, number, processes, idLines, originalIds, errors);
        }
        if (!header) { throw new ScenarioFormatException(List.of(error(0,
                "The file has no header line 'process_id,arrival_time,burst_time'."))); }
        if (count > Limits.MAX_PROCESSES) {
            errors.add(error(0, ScenarioValidator.csvMessageFor(Code.V_COUNT, 0, count)));
        }
        String name = settings.getOrDefault("name", "");
        if (name.isEmpty()) { name = safeName(fallbackName); }
        ValidationResult<String> parsedName = ScenarioValidator.parseName(name);
        if (!parsedName.ok()) { errors.add(error(settingLines.getOrDefault("name", 0),
                ScenarioValidator.csvMessageFor(Code.V_NAME, settingLines.getOrDefault("name", 1)))); }
        int quantum = Limits.DEFAULT_QUANTUM;
        if (settings.containsKey("quantum")) {
            ValidationResult<Integer> parsed = ScenarioValidator.parseQuantum(settings.get("quantum"));
            if (parsed.ok()) { quantum = parsed.value(); }
            else { errors.add(error(settingLines.get("quantum"), ScenarioValidator.csvMessageFor(Code.V_QUANTUM,
                    settingLines.get("quantum"), settings.get("quantum")))); }
        } else { warnings.add("No quantum setting found; using the default quantum 2."); }
        if (settings.containsKey("format_version") && !settings.get("format_version").equals("1")) {
            errors.add(error(0, "Unsupported format_version '" + settings.get("format_version")
                    + "'; this application reads version 1."));
        }
        applyArithmetic(settings, settingLines, processes, errors);
        if (!errors.isEmpty()) { throw new ScenarioFormatException(errors); }
        if (count == 0) { warnings.add("The file contains no processes."); }
        return new ScenarioLoadResult(new Scenario(parsedName.value(), processes, quantum), warnings);
    }

    private static void metadata(String text, int line, Map<String, String> settings,
                                 Map<String, Integer> settingLines, Set<String> seen,
                                 List<ValidationError> errors, List<String> warnings) {
        int equals = text.indexOf('=');
        if (equals < 0) { return; }
        String key = text.substring(1, equals).trim();
        String value = text.substring(equals + 1).trim();
        boolean arithmetic = key.startsWith(ARITHMETIC);
        if (arithmetic) { key = key.toLowerCase(Locale.ROOT); }
        if (!seen.add(key)) { errors.add(error(line, "setting '" + key + "' appears more than once.")); return; }
        if (!arithmetic && !Set.of("name", "quantum", "format_version").contains(key)) {
            warnings.add("Line " + line + ": unknown setting '" + key + "' ignored."); return;
        }
        settings.put(key, value); settingLines.put(key, line);
    }

    private static void applyArithmetic(Map<String, String> settings, Map<String, Integer> settingLines,
                                        List<ProcessSpec> processes, List<ValidationError> errors) {
        Map<String, Integer> rows = new HashMap<>();
        for (int i = 0; i < processes.size(); i++) {
            rows.put(processes.get(i).id().toLowerCase(Locale.ROOT), i);
        }
        for (Map.Entry<String, String> setting : settings.entrySet()) {
            String key = setting.getKey();
            if (!key.startsWith(ARITHMETIC)) { continue; }
            int line = settingLines.get(key);
            Integer row = rows.get(key.substring(ARITHMETIC.length()));
            if (row == null) {
                errors.add(error(line, "Arithmetic setting '" + key + "' needs a matching process row."));
                continue;
            }
            ProcessSpec process = processes.get(row);
            try {
                String[] fields = setting.getValue().split(",", -1);
                if (fields.length != 3) { throw new IllegalArgumentException("Expected three arithmetic fields."); }
                ArithmeticLesson arithmetic = new ArithmeticLesson(Operation.valueOf(fields[0].trim()),
                        ArithmeticLesson.parseOperand(fields[1]), ArithmeticLesson.parseOperand(fields[2]));
                processes.set(row, new ProcessSpec(process.id(), process.arrivalTime(), process.burstTime(), arithmetic));
            } catch (IllegalArgumentException invalid) {
                errors.add(error(line, "Arithmetic requires ADD or SUB, two whole numbers from -9999 to 9999, "
                        + "and a burst of 3."));
            }
        }
    }

    private static void parseRow(List<String> fields, int line, List<ProcessSpec> processes,
                                 Map<String, Integer> idLines, Map<String, String> originalIds,
                                 List<ValidationError> errors) {
        ValidationResult<String> id = ScenarioValidator.parseId(fields.get(0));
        ValidationResult<Integer> arrival = ScenarioValidator.parseArrival(fields.get(1));
        ValidationResult<Integer> burst = ScenarioValidator.parseBurst(fields.get(2));
        int previousErrors = errors.size();
        String key = fields.get(0).trim().toLowerCase(Locale.ROOT);
        if (!id.ok()) { errors.add(error(line, ScenarioValidator.csvMessageFor(fields.get(0).trim().isEmpty()
                ? Code.V_ID_EMPTY : Code.V_ID_FORMAT, line, idArguments(fields.get(0))))); }
        else if (idLines.containsKey(key)) { errors.add(error(line, ScenarioValidator.csvMessageFor(Code.V_ID_DUP,
                line, id.value(), idLines.get(key), originalIds.get(key)))); }
        else { idLines.put(key, line); originalIds.put(key, id.value()); }
        if (!arrival.ok()) { errors.add(error(line, numericMessage(Code.V_ARR_EMPTY, Code.V_ARR_RANGE,
                fields.get(1), line))); }
        if (!burst.ok()) { errors.add(error(line, numericMessage(Code.V_BUR_EMPTY, Code.V_BUR_RANGE,
                fields.get(2), line))); }
        if (previousErrors == errors.size()) { processes.add(new ProcessSpec(id.value(), arrival.value(), burst.value())); }
    }

    private static Object[] idArguments(String value) { return value.trim().isEmpty() ? new Object[0] : new Object[]{value}; }
    private static String numericMessage(Code empty, Code range, String raw, int line) {
        return raw.trim().isEmpty() ? ScenarioValidator.csvMessageFor(empty, line)
                : ScenarioValidator.csvMessageFor(range, line, raw);
    }
    private static String safeName(String raw) {
        StringBuilder clean = new StringBuilder();
        if (raw != null) { raw.codePoints().filter(c -> !Character.isISOControl(c)).forEach(clean::appendCodePoint); }
        String name = clean.toString().trim();
        if (name.codePointCount(0, name.length()) > Limits.MAX_NAME_LENGTH) {
            name = name.substring(0, name.offsetByCodePoints(0, Limits.MAX_NAME_LENGTH));
        }
        return name.isBlank() ? Limits.DEFAULT_NAME : name;
    }
    private static ValidationError error(int line, String message) {
        String full = line > 0 && !message.startsWith("Line ") ? "Line " + line + ": " + message : message;
        return new ValidationError(ValidationError.FIELD_PROCESSES, line, full);
    }
    private static ScenarioFormatException failure(int line, String message) {
        return new ScenarioFormatException(List.of(error(line, message)));
    }
}
