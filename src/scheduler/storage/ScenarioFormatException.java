package scheduler.storage;

import java.util.List;
import scheduler.model.ValidationError;

/** All errors in a rejected scenario file; callers must keep their existing editor state. */
public final class ScenarioFormatException extends Exception {
    private final List<ValidationError> errors;
    public ScenarioFormatException(List<ValidationError> errors) {
        super(errors.isEmpty() ? "Invalid scenario file." : errors.get(0).message());
        if (errors.isEmpty()) { throw new IllegalArgumentException("At least one error is required"); }
        this.errors = List.copyOf(errors);
    }
    public List<ValidationError> errors() { return errors; }
}
