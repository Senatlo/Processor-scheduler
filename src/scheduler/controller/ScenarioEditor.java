package scheduler.controller;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

import scheduler.engine.ScenarioValidator;
import scheduler.model.ArithmeticLesson;
import scheduler.model.Limits;
import scheduler.model.ProcessSpec;
import scheduler.model.Scenario;
import scheduler.model.ValidationError;
import scheduler.model.ValidationResult;

/**
 * The mutable, ordered process list being edited, with its name, quantum, file and dirty flag (DES-02 §4.1).
 * Listeners are notified after every effective change. The editor belongs to the Swing event thread but contains
 * no Swing code, so it is tested without a display.
 */
public final class ScenarioEditor {

    private final List<ProcessSpec> processes = new ArrayList<>();
    private final List<Runnable> listeners = new ArrayList<>();
    private String name = Limits.DEFAULT_NAME;
    private int quantum = Limits.DEFAULT_QUANTUM;
    private Path file;
    private boolean dirty;

    /** The processes in input order; the returned list is an unmodifiable copy. */
    public List<ProcessSpec> processes() {
        return List.copyOf(processes);
    }

    public String name() {
        return name;
    }

    public int quantum() {
        return quantum;
    }

    /** The file this scenario was last opened from or saved to, if any. */
    public Optional<Path> file() {
        return Optional.ofNullable(file);
    }

    /** True when there are unsaved changes (FR-PM-08). */
    public boolean isDirty() {
        return dirty;
    }

    /** FR-PM-01: appends a valid process; on failure the list is unchanged (FR-VAL-07). */
    public ValidationResult<ProcessSpec> add(String id, String arrival, String burst) {
        ValidationResult<ProcessSpec> result = ScenarioValidator.parseProcess(id, arrival, burst, processes, -1);
        if (result.ok()) {
            processes.add(result.value());
            markEdited();
        }
        return result;
    }

    /** FR-PM-02: replaces row {@code index} in place. <b>Pre:</b> {@code 0 <= index < size}. */
    public ValidationResult<ProcessSpec> update(int index, String id, String arrival, String burst) {
        checkIndex(index);
        ValidationResult<ProcessSpec> result = ScenarioValidator.parseProcess(id, arrival, burst, processes, index);
        if (result.ok()) {
            ArithmeticLesson arithmetic = processes.get(index).arithmetic();
            if (arithmetic != null) {
                ProcessSpec replacement = result.value();
                if (replacement.burstTime() != ArithmeticLesson.BURST) {
                    return ValidationResult.failure(List.of(new ValidationError(ValidationError.FIELD_BURST, 0,
                            "An arithmetic lesson uses exactly 3 CPU units.")));
                }
                result = ValidationResult.success(new ProcessSpec(replacement.id(), replacement.arrivalTime(),
                        replacement.burstTime(), arithmetic));
            }
            processes.set(index, result.value());
            markEdited();
        }
        return result;
    }

    /** FR-PM-03: removes the given rows and keeps the others in order. <b>Pre:</b> every index is valid. */
    public void delete(int... indices) {
        Objects.requireNonNull(indices, "indices");
        for (int index : indices) {
            checkIndex(index);
        }
        if (indices.length == 0) {
            return;
        }
        int[] ascending = Arrays.stream(indices).distinct().sorted().toArray();
        for (int i = ascending.length - 1; i >= 0; i--) {
            processes.remove(ascending[i]);
        }
        markEdited();
    }

    /** FR-PM-05: swaps row {@code index} with the row above; returns false with no change for the first row. */
    public boolean moveUp(int index) {
        checkIndex(index);
        if (index == 0) {
            return false;
        }
        Collections.swap(processes, index - 1, index);
        markEdited();
        return true;
    }

    /** FR-PM-05: swaps row {@code index} with the row below; returns false with no change for the last row. */
    public boolean moveDown(int index) {
        checkIndex(index);
        if (index == processes.size() - 1) {
            return false;
        }
        Collections.swap(processes, index, index + 1);
        markEdited();
        return true;
    }

    /** FR-PM-04: an empty "Untitled" scenario with q=2 and no file; the GUI asks for confirmation first. */
    public void reset() {
        name = Limits.DEFAULT_NAME;
        processes.clear();
        quantum = Limits.DEFAULT_QUANTUM;
        file = null;
        dirty = false;
        notifyListeners();
    }

    /** FR-PM-07: applies a valid name; returns the errors (empty on success). Dirty only if the name changes. */
    public List<ValidationError> setName(String raw) {
        ValidationResult<String> result = ScenarioValidator.parseName(raw);
        if (result.ok() && !result.value().equals(name)) {
            name = result.value();
            markEdited();
        }
        return result.errors();
    }

    /** Sets the quantum. <b>Pre:</b> {@code 1 <= q <= 1000}. Dirty only if the value changes. */
    public void setQuantum(int q) {
        if (!Limits.isValidQuantum(q)) {
            throw new IllegalArgumentException("Quantum out of range: " + q);
        }
        if (q != quantum) {
            quantum = q;
            markEdited();
        }
    }

    /** Loads a scenario after Open, Load Example or Open History; {@code fileOrNull} is null when there is no file. */
    public void replaceWith(Scenario scenario, Path fileOrNull) {
        applyScenario(scenario, fileOrNull, false);
    }

    /** Starts a scenario created from user inputs and marks it as unsaved. */
    public void startDraft(Scenario scenario) {
        applyScenario(scenario, null, true);
    }

    private void applyScenario(Scenario scenario, Path fileOrNull, boolean unsaved) {
        Objects.requireNonNull(scenario, "scenario");
        name = scenario.name();
        processes.clear();
        processes.addAll(scenario.processes());
        quantum = scenario.quantum();
        file = fileOrNull;
        dirty = unsaved;
        notifyListeners();
    }

    /** Records a successful save; call it only after the write has succeeded. */
    public void markSaved(Path savedFile) {
        file = Objects.requireNonNull(savedFile, "savedFile");
        dirty = false;
        notifyListeners();
    }

    /** An immutable copy of the current state for the engine and storage. */
    public Scenario snapshot() {
        return new Scenario(name, processes, quantum);
    }

    /** FR-PM-06: the first unused ID {@code P<k>}, starting at k = n + 1 and compared case-insensitively. */
    public String suggestNextId() {
        int k = processes.size() + 1;
        while (isUsed("P" + k)) {
            k++;
        }
        return "P" + k;
    }

    public void addChangeListener(Runnable listener) {
        listeners.add(Objects.requireNonNull(listener, "listener"));
    }

    private boolean isUsed(String id) {
        for (ProcessSpec process : processes) {
            if (process.id().equalsIgnoreCase(id)) {
                return true;
            }
        }
        return false;
    }

    private void checkIndex(int index) {
        if (index < 0 || index >= processes.size()) {
            throw new IllegalArgumentException("Row index out of range: " + index);
        }
    }

    private void markEdited() {
        dirty = true;
        notifyListeners();
    }

    private void notifyListeners() {
        for (Runnable listener : List.copyOf(listeners)) {
            listener.run();
        }
    }
}
