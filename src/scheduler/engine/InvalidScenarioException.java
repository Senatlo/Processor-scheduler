package scheduler.engine;

import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;

import scheduler.model.ValidationError;

/**
 * Thrown when a valid scenario still cannot be simulated: it is empty (FR-VAL-08) or exceeds the slice limit
 * (FR-VAL-09). It carries the user-facing errors (DES-02 §3.3).
 */
public final class InvalidScenarioException extends RuntimeException {

    private final List<ValidationError> errors;

    public InvalidScenarioException(List<ValidationError> errors) {
        super(joinMessages(errors));
        this.errors = List.copyOf(errors);
    }

    /** The errors to show the user; the list is unmodifiable. */
    public List<ValidationError> errors() {
        return errors;
    }

    private static String joinMessages(List<ValidationError> errors) {
        Objects.requireNonNull(errors, "errors");
        if (errors.isEmpty()) {
            throw new IllegalArgumentException("An invalid scenario needs at least one error");
        }
        return errors.stream().map(ValidationError::message).collect(Collectors.joining(" "));
    }
}
