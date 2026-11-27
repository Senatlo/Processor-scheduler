package scheduler.model;

import java.util.List;
import java.util.Objects;

/**
 * Either a parsed value or the errors that prevented it (DES-02 §2.2): {@code ok()} ⇔ no errors ⇔ a value.
 *
 * @param <T> the type of the parsed value
 */
public record ValidationResult<T>(T value, List<ValidationError> errors) {

    public ValidationResult {
        errors = List.copyOf(Objects.requireNonNull(errors, "errors"));
        if ((value != null) != errors.isEmpty()) {
            throw new IllegalArgumentException("A result holds either a value or errors, never both or neither");
        }
    }

    /** A successful result holding {@code value}. */
    public static <T> ValidationResult<T> success(T value) {
        return new ValidationResult<>(Objects.requireNonNull(value, "value"), List.of());
    }

    /** A failed result holding at least one error. */
    public static <T> ValidationResult<T> failure(List<ValidationError> errors) {
        return new ValidationResult<>(null, errors);
    }

    /** True when the input was accepted. */
    public boolean ok() {
        return errors.isEmpty();
    }
}
