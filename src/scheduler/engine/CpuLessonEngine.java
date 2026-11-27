package scheduler.engine;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import scheduler.model.ArithmeticLesson;
import scheduler.model.CpuLessonSnapshot;
import scheduler.model.CpuLessonSnapshot.CodeWord;
import scheduler.model.CpuLessonSnapshot.Instruction;
import scheduler.model.CpuLessonSnapshot.Operation;
import scheduler.model.CpuLessonSnapshot.ProcessContext;
import scheduler.model.CpuLessonSnapshot.Registers;
import scheduler.model.CpuLessonSnapshot.Stage;
import scheduler.model.Limits;
import scheduler.model.ProcessSpec;
import scheduler.model.ProcessStatus;
import scheduler.model.SimulationResult;
import scheduler.model.TimelineSnapshot;

/** Pure DES-08 teaching derivation; never modifies a schedule, RAM on the host, or persistent files. */
public final class CpuLessonEngine {
    private static final List<Operation> CYCLE = List.of(Operation.LOAD, Operation.ADD, Operation.STORE);

    private CpuLessonEngine() { }

    public record ProgramPreview(int initialData, int finalData, int finalAccumulator, int fullCycles,
                                 List<Operation> cycle, List<Operation> remainder) {
        public ProgramPreview {
            cycle = List.copyOf(cycle);
            remainder = List.copyOf(remainder);
        }
    }

    public static ProgramPreview previewProgram(int inputIndex, int burst) {
        if (inputIndex < 0 || inputIndex >= Limits.MAX_PROCESSES || !Limits.isValidBurst(burst)) {
            throw new IllegalArgumentException("Invalid process position or burst");
        }
        int initial = initialData(inputIndex);
        int stored = committedData(initial, burst);
        return new ProgramPreview(initial, stored, accumulator(stored, burst), burst / CYCLE.size(),
                CYCLE, CYCLE.subList(0, burst % CYCLE.size()));
    }

    private static int initialData(int inputIndex) { return 10 * (inputIndex + 1); }

    private static int committedData(int initial, int completed) { return initial + completed / CYCLE.size(); }

    private static int accumulator(int stored, int completed) {
        return completed == 0 ? 0 : stored + (completed % CYCLE.size() == 2 ? 1 : 0);
    }

    public static ProgramPreview previewProgram(ArithmeticLesson arithmetic) {
        return new ProgramPreview(arithmetic.first(), arithmetic.result(), arithmetic.result(), 1,
                List.of(Operation.LOAD, arithmetic.operation(), Operation.STORE), List.of());
    }

    public static CpuLessonSnapshot inspect(SimulationResult result, TimelineSnapshot snapshot,
                                            String selectedId, Stage requested) {
        Objects.requireNonNull(result, "result");
        Objects.requireNonNull(snapshot, "snapshot");
        Objects.requireNonNull(requested, "stage");
        List<ProcessContext> contexts = contexts(result, snapshot);
        String id = selectedId == null ? snapshot.runningProcessId() : selectedId;
        ProcessContext selected = id == null ? null : contexts.stream()
                .filter(context -> context.processId().equals(id)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Unknown lesson process: " + id));
        boolean executable = selected != null && id.equals(snapshot.runningProcessId());
        Stage stage = executable ? requested : Stage.BEFORE;
        Instruction instruction = selected == null || selected.completedInstructions() == selected.burst()
                ? null : instruction(selected, selected.completedInstructions());
        Registers registers = selected == null ? null : registers(selected, instruction, stage);
        return new CpuLessonSnapshot(snapshot.time(), snapshot.runningProcessId(), selected, stage, registers,
                instruction, code(selected), contexts, narration(selected, instruction, stage, registers, executable, snapshot));
    }

    private static List<ProcessContext> contexts(SimulationResult result, TimelineSnapshot snapshot) {
        List<ProcessContext> contexts = new ArrayList<>();
        for (int i = 0; i < result.scenario().processes().size(); i++) {
            ProcessSpec spec = result.scenario().processes().get(i);
            ProcessStatus status = snapshot.processes().get(i);
            if (!status.processId().equals(spec.id())) {
                throw new IllegalArgumentException("Lesson snapshot process order does not match result");
            }
            int completed = spec.burstTime() - status.remaining();
            ArithmeticLesson arithmetic = spec.arithmetic();
            int stored;
            int r0;
            if (arithmetic == null) {
                stored = committedData(initialData(i), completed);
                r0 = accumulator(stored, completed);
            } else {
                stored = completed == ArithmeticLesson.BURST ? arithmetic.result() : arithmetic.first();
                r0 = switch (completed) {
                    case 0 -> 0;
                    case 1 -> arithmetic.first();
                    default -> arithmetic.result();
                };
            }
            int base = 4096 + 4096 * i;
            contexts.add(new ProcessContext(spec.id(), status.state(), completed, spec.burstTime(), base,
                    base + 4 * completed, r0, 1_000_000 + 4 * i, stored, arithmetic));
        }
        return List.copyOf(contexts);
    }

    public static Instruction instruction(ProcessContext context, int index) {
        Objects.requireNonNull(context, "context");
        if (index < 0 || index >= context.burst()) { throw new IllegalArgumentException("Instruction out of program"); }
        Operation operation = CYCLE.get(index % CYCLE.size());
        int operand = 1;
        if (operation == Operation.ADD && context.arithmetic() != null) {
            operation = context.arithmetic().operation();
            operand = context.arithmetic().second();
        }
        String text = switch (operation) {
            case LOAD -> "LOAD R0, [X]";
            case ADD, SUB -> operation + " R0, #" + operand;
            case STORE -> "STORE [X], R0";
        };
        return new Instruction(index, context.codeBase() + index * 4, operation, operand, text);
    }

    private static List<CodeWord> code(ProcessContext selected) {
        if (selected == null) { return List.of(); }
        int start = Math.max(0, Math.min(selected.burst() - 8, selected.completedInstructions() - 2));
        List<CodeWord> code = new ArrayList<>();
        for (int i = start; i < Math.min(selected.burst(), start + 8); i++) {
            Instruction instruction = instruction(selected, i);
            code.add(new CodeWord(instruction.address(), instruction.text(), i == selected.completedInstructions()));
        }
        return List.copyOf(code);
    }

    private static Registers registers(ProcessContext context, Instruction instruction, Stage stage) {
        int pc = context.pc(), r0 = context.r0(), preview = context.dataValue();
        String ir = "(empty)", mdr = "(empty)";
        Integer mar = null, alu = null;
        if (instruction != null && stage != Stage.BEFORE) {
            ir = instruction.text();
            mdr = instruction.text();
            mar = pc;
            if (stage.ordinal() >= Stage.EXECUTE.ordinal()) {
                if (instruction.operation().isArithmetic()) {
                    alu = instruction.operation().apply(r0, instruction.operand());
                } else {
                    alu = context.dataAddress();
                    mar = context.dataAddress();
                }
            }
            if (stage.ordinal() >= Stage.MEMORY.ordinal()) {
                if (instruction.operation() == Operation.LOAD) { mdr = Integer.toString(context.dataValue()); }
                if (instruction.operation() == Operation.STORE) { mdr = Integer.toString(r0); preview = r0; }
            }
            if (stage == Stage.WRITE_BACK) {
                if (instruction.operation() == Operation.LOAD) { r0 = context.dataValue(); }
                if (instruction.operation().isArithmetic()) { r0 = alu; }
                pc += 4;
            }
        }
        return new Registers(pc, ir, r0, mar, mdr, alu, preview);
    }

    private static String narration(ProcessContext selected, Instruction instruction, Stage stage,
                                    Registers registers, boolean executable, TimelineSnapshot snapshot) {
        if (selected == null) {
            return snapshot.finished() ? "All processes completed. Inspect a saved context to see its final PC/R0/RAM."
                    : "CPU is idle: no instruction fetch or data transfer. You may inspect a saved process context.";
        }
        if (!executable) {
            return selected.processId() + " is " + selected.state().label()
                    + ": showing committed PC/R0/private X only. It cannot execute while it is not on the CPU.";
        }
        if (instruction == null) { return "This process has completed its teaching program."; }
        return switch (stage) {
            case BEFORE -> "Inspect instruction " + (instruction.index() + 1) + " of " + selected.burst()
                    + " inside this CPU unit. Next micro-step fetches the instruction; scheduler time stays fixed.";
            case FETCH -> "FETCH: PC selects code RAM; the instruction travels through MDR into IR. PC stays fixed.";
            case DECODE -> "DECODE: the control unit reads IR, selects " + instruction.operation()
                    + ", and reads R0=" + selected.r0() + ". Decoding writes neither RAM nor R0.";
            case EXECUTE -> instruction.operation().isArithmetic()
                    ? "The ALU calculates " + instruction.expression(Integer.toString(selected.r0()))
                        + " = " + registers.aluOut() + ". Write-back puts the result in ACC."
                    : "EXECUTE: ALU forms X's address " + selected.dataAddress() + "; MAR receives the address.";
            case MEMORY -> switch (instruction.operation()) {
                case LOAD -> "MEMORY READ: RAM[X]=" + selected.dataValue()
                        + " travels into MDR. R0 has not been written yet.";
                case ADD, SUB -> "The ALU result waits for register write-back. Data RAM stays unchanged.";
                case STORE -> storePreviewMessage(selected, registers);
            };
            case WRITE_BACK -> instruction.operation() == Operation.STORE
                    ? storePreviewMessage(selected, registers) + " The PC advances by 4 in this preview."
                    : "WRITE-BACK: " + (instruction.operation() == Operation.LOAD ? "MDR" : "ALU")
                        + " sends " + registers.r0() + " to R0 (previous value " + selected.r0() + "). "
                        + "PC advances by 4 in this preview. Scheduler Step commits this completed CPU unit.";
        };
    }

    private static String storePreviewMessage(ProcessContext process, Registers registers) {
        return "RAM still holds " + process.dataValue() + ". When the scheduler advances, RAM will hold "
                + registers.previewData() + ".";
    }
}
