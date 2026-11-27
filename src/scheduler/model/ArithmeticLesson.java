package scheduler.model;

import java.util.Objects;
import scheduler.model.CpuLessonSnapshot.Operation;

/** A three-instruction teaching program with a signed, immediate second operand. */
public record ArithmeticLesson(Operation operation, int first, int second) {
    public static final int BURST = 3;
    public static final int MAX_OPERAND = 9999;

    public ArithmeticLesson {
        Objects.requireNonNull(operation, "operation");
        if (!operation.isArithmetic()) {
            throw new IllegalArgumentException("Choose ADD or SUB for the arithmetic lesson.");
        }
        if (!inRange(first) || !inRange(second)) {
            throw new IllegalArgumentException("Enter whole numbers from -9999 to 9999.");
        }
    }

    public static int parseOperand(String text) {
        int value = Integer.parseInt(text.trim());
        if (!inRange(value)) { throw new NumberFormatException("Operand is out of range."); }
        return value;
    }

    public int result() { return operation.apply(first, second); }

    private static boolean inRange(int value) { return value >= -MAX_OPERAND && value <= MAX_OPERAND; }
}
