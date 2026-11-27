package scheduler.engine;

import java.util.List;
import java.util.Locale;
import scheduler.model.AlgorithmType;
import scheduler.model.ArithmeticLesson;
import scheduler.model.CpuLessonSnapshot;
import scheduler.model.CpuLessonSnapshot.Operation;
import scheduler.model.CpuLessonSnapshot.ProcessContext;
import scheduler.model.CpuLessonSnapshot.Stage;
import scheduler.model.ExampleWorkloads;
import scheduler.model.Formats;
import scheduler.model.Limits;
import scheduler.model.ProcessSpec;
import scheduler.model.ProcessState;
import scheduler.model.Scenario;
import scheduler.model.SimulationResult;
import scheduler.testing.Check;
import scheduler.testing.TestSuite;
import scheduler.ui.HelpContent;

/** Hand-derived DES-08 / QA-02 CPU-lesson oracles; no scheduling result is used as a numeric oracle. */
public final class CpuLessonEngineTest implements TestSuite {
    @Override public String name() { return "CpuLessonEngineTest"; }
    @Override public List<Test> tests() {
        return List.of(new Test("TC-CPU-01 program private RAM and non-overlapping address bounds", this::program),
                new Test("TC-CPU-02 LOAD ADD STORE micro-stage literal register values", this::stages),
                new Test("TC-CPU-03 STORE preview is separate from committed RAM", this::preview),
                new Test("TC-CPU-04 inactive idle and finished contexts cannot execute", this::eligibility),
                new Test("TC-CPU-05 RR context save restore and finish values", this::switches),
                new Test("TC-CPU-06 bounded immutable lesson and offline abstraction help", this::boundsAndHelp),
                new Test("TC-CPU-07 custom ADD and SUB through ALU, ACC and RAM", this::arithmetic),
                new Test("UNIT instruction preview handles short and repeated programs", this::programPreview));
    }

    private static SimulationResult result() { return new SchedulerEngine().simulate(Fixtures.f01(2), AlgorithmType.RR); }
    private static CpuLessonSnapshot at(SimulationResult result, int time, String id, Stage stage) {
        return CpuLessonEngine.inspect(result, SnapshotCalculator.at(result, time), id, stage);
    }
    private static ProcessContext context(CpuLessonSnapshot view, String id) {
        return view.contexts().stream().filter(row -> row.processId().equals(id)).findFirst().orElseThrow();
    }
    private static void values(ProcessContext value, int pc, int r0, int ram) {
        Check.equal(pc, value.pc(), "saved PC");
        Check.equal(r0, value.r0(), "saved R0");
        Check.equal(ram, value.dataValue(), "committed X");
    }

    private void arithmetic() {
        checkArithmetic(Operation.ADD, 7, 5, 12);
        checkArithmetic(Operation.SUB, 7, 12, -5);
        checkArithmetic(Operation.SUB, -9999, 9999, -19998);
        Check.throwsType(NumberFormatException.class, () -> ArithmeticLesson.parseOperand("7.5"), "whole numbers only");
        Check.throwsType(NumberFormatException.class, () -> ArithmeticLesson.parseOperand("10000"), "operand bound");
        var lesson = new ArithmeticLesson(Operation.SUB, 7, 12);
        var editor = new scheduler.controller.ScenarioEditor();
        editor.startDraft(new Scenario("Arithmetic lesson", List.of(new ProcessSpec("P1", 0, 3, lesson)), 2));
        Check.isTrue(editor.isDirty(), "user-supplied lesson is unsaved");
        Check.isFalse(editor.update(0, "NewId", "2", "4").ok(), "arithmetic burst is fixed");
        Check.equal(new ProcessSpec("NewId", 2, 3, lesson), editor.update(0, "NewId", "2", "3").value(),
                "editing ID and arrival preserves arithmetic");
    }

    private static void checkArithmetic(Operation operation, int first, int second, int expected) {
        var recipe = new ArithmeticLesson(operation, first, second);
        var scenario = new Scenario("Arithmetic lesson", List.of(new ProcessSpec("P1", 0, 3, recipe)), 2);
        var result = new SchedulerEngine().simulate(scenario, AlgorithmType.FCFS);
        var loaded = at(result, 0, "P1", Stage.WRITE_BACK);
        Check.equal(first, loaded.registers().r0(), "LOAD previews first input in ACC");
        var execute = at(result, 1, "P1", Stage.EXECUTE);
        Check.equal(operation, execute.instruction().operation(), "selected opcode");
        Check.equal(second, execute.instruction().operand(), "second input as immediate");
        Check.equal(expected, execute.registers().aluOut(), "ALU output");
        Check.equal(first, execute.registers().r0(), "Execute retains ACC until write-back");
        var writeBack = at(result, 1, "P1", Stage.WRITE_BACK);
        Check.equal(expected, writeBack.registers().r0(), "write-back previews ACC result");
        var store = at(result, 2, "P1", Stage.MEMORY);
        Check.equal(first, store.selected().dataValue(), "STORE committed X before step");
        Check.equal(expected, store.registers().previewData(), "STORE previews RAM change");
        values(at(result, 3, "P1", Stage.BEFORE).selected(), 4108, expected, expected);
    }

    private void programPreview() {
        var load = CpuLessonEngine.previewProgram(0, 1);
        Check.equal(List.of(Operation.LOAD), load.remainder(), "LOAD only");
        Check.equal(10, load.finalData(), "LOAD leaves X at 10");
        Check.equal(10, load.finalAccumulator(), "LOAD leaves ACC at 10");
        var add = CpuLessonEngine.previewProgram(0, 2);
        Check.equal(List.of(Operation.LOAD, Operation.ADD), add.remainder(), "LOAD and ADD");
        Check.equal(10, add.finalData(), "ADD leaves X at 10");
        Check.equal(11, add.finalAccumulator(), "ADD leaves ACC at 11");
        var store = CpuLessonEngine.previewProgram(0, 3);
        Check.equal(10, store.initialData(), "first row starts at 10");
        Check.equal(1, store.fullCycles(), "one full cycle");
        Check.equal(List.of(), store.remainder(), "no remainder");
        Check.equal(11, store.finalData(), "STORE leaves X at 11");
        Check.equal(11, store.finalAccumulator(), "STORE leaves ACC at 11");
        var secondRow = CpuLessonEngine.previewProgram(1, 5);
        Check.equal(20, secondRow.initialData(), "second row starts at 20");
        Check.equal(1, secondRow.fullCycles(), "one full cycle before LOAD and ADD");
        Check.equal(List.of(Operation.LOAD, Operation.ADD), secondRow.remainder(), "partial second cycle");
        Check.equal(21, secondRow.finalData(), "one value stored");
        Check.equal(22, secondRow.finalAccumulator(), "second ADD reaches 22");
        var max = CpuLessonEngine.previewProgram(0, 1000);
        Check.equal(333, max.fullCycles(), "maximum burst cycle count");
        Check.equal(List.of(Operation.LOAD), max.remainder(), "final LOAD");
        Check.equal(343, max.finalData(), "maximum first-row X");
        Check.equal(343, max.finalAccumulator(), "maximum first-row ACC");
    }

    private void program() {
        CpuLessonSnapshot zero = at(result(), 0, null, Stage.BEFORE);
        ProcessContext p1 = context(zero, "P1"), p2 = context(zero, "P2"), p3 = context(zero, "P3");
        values(p1, 4096, 0, 10); values(p2, 8192, 0, 20); values(p3, 12288, 0, 30);
        Check.equal(List.of(1000000, 1000004, 1000008),
                zero.contexts().stream().map(ProcessContext::dataAddress).toList(), "private data addresses");
        Check.equal(List.of(Operation.LOAD, Operation.ADD, Operation.STORE),
                List.of(CpuLessonEngine.instruction(p1, 0).operation(), CpuLessonEngine.instruction(p1, 1).operation(),
                        CpuLessonEngine.instruction(p1, 2).operation()), "repeated operations");
        Check.equal(List.of(4096, 4100, 4104), List.of(CpuLessonEngine.instruction(p1, 0).address(),
                CpuLessonEngine.instruction(p1, 1).address(), CpuLessonEngine.instruction(p1, 2).address()), "code words");
        ProcessContext last = new ProcessContext("P100", ProcessState.READY, 0, 1000, 409600, 409600, 0, 1000396, 1000, null);
        Check.equal(413596, CpuLessonEngine.instruction(last, 999).address(), "maximum instruction address");
        Check.isTrue(413596 < 1000000, "code and data regions cannot overlap");
        Check.isTrue(Limits.MAX_BURST * 4 <= 4096, "code region fits every permitted burst");
        Locale previous = Locale.getDefault();
        try { Locale.setDefault(Locale.forLanguageTag("ar-SA"));
            Check.equal("0x001000", Formats.address(4096), "ROOT address digits");
        } finally { Locale.setDefault(previous); }
    }

    private void stages() {
        SimulationResult result = result();
        var before = at(result, 0, null, Stage.BEFORE).registers();
        Check.equal(4096, before.pc(), "before PC"); Check.equal(0, before.r0(), "before R0");
        Check.equal(null, before.mar(), "before MAR"); Check.equal(null, before.aluOut(), "before ALU");
        Check.equal("(empty)", before.ir(), "before IR");
        var fetch = at(result, 0, null, Stage.FETCH).registers();
        Check.equal(4096, fetch.mar(), "fetch MAR");
        Check.equal("LOAD R0, [X]", fetch.ir(), "IR fetched");
        Check.equal("LOAD R0, [X]", fetch.mdr(), "symbolic instruction word in MDR");
        Check.equal(fetch, at(result, 0, null, Stage.DECODE).registers(), "decode has no writes");
        var execute = at(result, 0, null, Stage.EXECUTE).registers();
        Check.equal(1000000, execute.mar(), "effective MAR"); Check.equal(1000000, execute.aluOut(), "address ALU");
        var memory = at(result, 0, null, Stage.MEMORY).registers();
        Check.equal("10", memory.mdr(), "LOAD reads RAM"); Check.equal(0, memory.r0(), "not written before WB");
        var load = at(result, 0, null, Stage.WRITE_BACK).registers();
        Check.equal(4100, load.pc(), "LOAD next PC"); Check.equal(10, load.r0(), "LOAD WB R0");
        Check.equal(11, at(result, 1, null, Stage.EXECUTE).registers().aluOut(), "ADD arithmetic");
        Check.equal("ADD R0, #1", at(result, 1, null, Stage.MEMORY).registers().mdr(), "ADD no data RAM read");
        var add = at(result, 1, null, Stage.WRITE_BACK).registers();
        Check.equal(4104, add.pc(), "ADD next PC"); Check.equal(11, add.r0(), "ADD R0");
        Check.equal(10, add.previewData(), "ADD no RAM write");
        var store = at(result, 5, null, Stage.WRITE_BACK).registers();
        Check.equal(4108, store.pc(), "STORE next PC"); Check.equal(11, store.r0(), "STORE no R0 write");
        Check.equal("11", store.mdr(), "STORE data in MDR"); Check.equal(11, store.previewData(), "STORE preview");
    }

    private void preview() {
        SimulationResult result = result();
        CpuLessonSnapshot execute = at(result, 5, null, Stage.EXECUTE);
        Check.equal(10, execute.registers().previewData(), "no store in Execute");
        CpuLessonSnapshot memory = at(result, 5, null, Stage.MEMORY);
        values(memory.selected(), 4104, 11, 10);
        Check.equal(11, memory.registers().previewData(), "STORE preview changed");
        values(context(memory, "P2"), 8200, 21, 20);
        values(context(memory, "P3"), 12292, 30, 30);
        values(at(result, 6, "P1", Stage.BEFORE).selected(), 4108, 11, 11);
        Check.equal(10, at(result, 5, "P1", Stage.BEFORE).selected().dataValue(), "no mutation when inspecting backwards");
    }

    private void eligibility() {
        SimulationResult result = result();
        CpuLessonSnapshot waiting = at(result, 2, "P1", Stage.WRITE_BACK);
        Check.isFalse(waiting.canExecute(), "ready process not executing");
        Check.equal(Stage.BEFORE, waiting.stage(), "inactive forces before");
        Check.isTrue(at(result, 2, null, Stage.BEFORE).canExecute(), "follow CPU P2");
        Check.isFalse(at(result, 5, "P3", Stage.FETCH).canExecute(), "completed process");
        SimulationResult idle = new SchedulerEngine().simulate(Fixtures.f02(), AlgorithmType.RR);
        Check.equal(null, at(idle, 0, null, Stage.FETCH).selected(), "idle follows no CPU");
        Check.isFalse(at(idle, 0, "P1", Stage.FETCH).canExecute(), "not arrived cannot execute");
        Check.isFalse(at(result, 10, null, Stage.FETCH).canExecute(), "finished cannot execute");
    }

    private void switches() {
        SimulationResult result = result();
        values(context(at(result, 2, null, Stage.BEFORE), "P1"), 4104, 11, 10);
        values(at(result, 2, null, Stage.BEFORE).selected(), 8192, 0, 20);
        values(at(result, 4, "P2", Stage.BEFORE).selected(), 8200, 21, 20);
        Check.equal("STORE [X], R0", at(result, 5, null, Stage.FETCH).registers().ir(), "P1 resumes STORE");
        CpuLessonSnapshot end = at(result, 10, null, Stage.BEFORE);
        values(context(end, "P1"), 4120, 12, 12);
        values(context(end, "P2"), 8204, 21, 21);
        values(context(end, "P3"), 12292, 30, 30);
        Check.equal(10L, result.summary().totalWaiting(), "original scheduling metric unchanged");
        Scenario maximum = new Scenario("Maximum program", List.of(new ProcessSpec("A", 0, 1000)), 1000);
        SimulationResult maximumResult = new SchedulerEngine().simulate(maximum, AlgorithmType.FCFS);
        values(at(maximumResult, 997, "A", Stage.BEFORE).selected(), 8084, 342, 342);
        values(at(maximumResult, 998, "A", Stage.BEFORE).selected(), 8088, 343, 342);
        values(at(maximumResult, 999, "A", Stage.BEFORE).selected(), 8092, 343, 343);
        values(at(maximumResult, 1000, "A", Stage.BEFORE).selected(), 8096, 343, 343);
    }

    private void boundsAndHelp() {
        SimulationResult result = new SchedulerEngine().simulate(ExampleWorkloads.all().get(5).scenario(), AlgorithmType.RR);
        CpuLessonSnapshot lesson = at(result, 0, "P001", Stage.FETCH);
        Check.equal(100, lesson.contexts().size(), "bounded data/context rows");
        Check.isTrue(lesson.code().size() <= 8, "code window bounded");
        Check.unmodifiable(lesson.contexts(), "contexts immutable"); Check.unmodifiable(lesson.code(), "code immutable");
        String help = HelpContent.html(9);
        for (String term : List.of("Teaching model", "LOAD", "STORE", "Write-back", "preview", "pipeline", "cache")) {
            Check.isTrue(help.contains(term), "help: " + term);
        }
        Scenario shortProgram = new Scenario("One instruction", List.of(new ProcessSpec("A", 0, 1)), 2);
        SimulationResult shortResult = new SchedulerEngine().simulate(shortProgram, AlgorithmType.FCFS);
        CpuLessonSnapshot finished = at(shortResult, 1, "A", Stage.BEFORE);
        Check.equal(null, finished.instruction(), "short program completed after LOAD");
        values(finished.selected(), 4100, 10, 10);
    }
}
