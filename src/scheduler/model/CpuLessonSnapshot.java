package scheduler.model;

import java.util.List;
import java.util.Objects;

/** Immutable values for the explicitly simplified CPU/RAM lesson (DES-08); not a hardware execution trace. */
public record CpuLessonSnapshot(int time, String currentCpuId, ProcessContext selected, Stage stage,
                                 Registers registers, Instruction instruction, List<CodeWord> code,
                                 List<ProcessContext> contexts, String narration) {
    public enum Stage {
        BEFORE("Before cycle"), FETCH("Fetch"), DECODE("Decode"), EXECUTE("Execute"),
        MEMORY("Memory Access"), WRITE_BACK("Write-back");
        private final String label;
        Stage(String label) { this.label = label; }
        public String label() { return label; }
    }

    public enum Operation {
        LOAD, ADD, SUB, STORE;

        public boolean isArithmetic() { return this == ADD || this == SUB; }

        public int apply(int accumulator, int operand) {
            return switch (this) {
                case ADD -> accumulator + operand;
                case SUB -> accumulator - operand;
                default -> throw new IllegalStateException("The operation does not perform arithmetic.");
            };
        }
    }

    /** Committed context at scheduler time t, independently retained for each process. */
    public record ProcessContext(String processId, ProcessState state, int completedInstructions, int burst,
                                 int codeBase, int pc, int r0, int dataAddress, int dataValue,
                                 ArithmeticLesson arithmetic) {
        public ProcessContext {
            Objects.requireNonNull(processId, "processId");
            Objects.requireNonNull(state, "state");
            if (!Limits.isValidId(processId) || !Limits.isValidBurst(burst)
                    || completedInstructions < 0 || completedInstructions > burst
                    || codeBase < 0 || pc != codeBase + 4 * completedInstructions || dataAddress < 0) {
                throw new IllegalArgumentException("Invalid CPU lesson context");
            }
        }
    }

    public record Instruction(int index, int address, Operation operation, int operand, String text) {
        public Instruction {
            Objects.requireNonNull(operation, "operation");
            Objects.requireNonNull(text, "text");
            if (index < 0 || address < 0 || text.isBlank()) { throw new IllegalArgumentException("Invalid instruction"); }
        }

        public String expression(String left) {
            String right = operand < 0 ? "(" + operand + ")" : Integer.toString(operand);
            return left + (operation == Operation.SUB ? " − " : " + ") + right;
        }
    }

    /** Current instruction preview; nullable MAR/ALU-out mean no value has been produced in this cycle. */
    public record Registers(int pc, String ir, int r0, Integer mar, String mdr, Integer aluOut, int previewData) {
        public Registers { Objects.requireNonNull(ir, "ir"); Objects.requireNonNull(mdr, "mdr"); }
    }

    public record CodeWord(int address, String text, boolean current) {
        public CodeWord { Objects.requireNonNull(text, "text"); }
    }

    public CpuLessonSnapshot {
        Objects.requireNonNull(stage, "stage");
        Objects.requireNonNull(narration, "narration");
        code = List.copyOf(code);
        contexts = List.copyOf(contexts);
        if (time < 0 || (selected == null) != (registers == null)) {
            throw new IllegalArgumentException("Invalid CPU lesson snapshot");
        }
    }

    public boolean canExecute() {
        return selected != null && selected.processId().equals(currentCpuId)
                && selected.state() == ProcessState.RUNNING && instruction != null;
    }
}
