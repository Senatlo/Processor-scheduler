package scheduler.ui;

import java.awt.Component;
import java.awt.Container;
import java.awt.GraphicsEnvironment;
import java.awt.Window;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.FutureTask;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Predicate;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JFileChooser;
import javax.swing.JMenu;
import javax.swing.JMenuBar;
import javax.swing.JMenuItem;
import javax.swing.MenuSelectionManager;
import javax.swing.JPopupMenu;
import javax.swing.JLabel;
import javax.swing.JViewport;
import javax.swing.JTabbedPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;

import scheduler.controller.AppController;
import scheduler.controller.PlaybackController;
import scheduler.controller.PlaybackSpeed;
import scheduler.controller.PlaybackState;
import scheduler.controller.ScenarioEditor;
import scheduler.engine.ComparisonService;
import scheduler.engine.SchedulerEngine;
import scheduler.model.AlgorithmType;
import scheduler.model.ArithmeticLesson;
import scheduler.model.ExampleWorkloads;
import scheduler.model.EventType;
import scheduler.model.ProcessSpec;
import scheduler.model.Scenario;
import scheduler.model.CpuLessonSnapshot.Stage;
import scheduler.model.CpuLessonSnapshot.Operation;
import scheduler.model.SimulationResult;
import scheduler.storage.AppLog;
import scheduler.storage.DataDirectory;
import scheduler.storage.HistoryStore;
import scheduler.storage.ResultExporter;
import scheduler.storage.ScenarioFileStore;
import scheduler.testing.Check;
import scheduler.testing.TempDir;

/**
 * Opt-in visible desktop smoke check. This is deliberately outside TestRunner: it needs an interactive desktop.
 * It drives real menu/button actions, and reports controller-only file checks separately from GUI evidence.
 */
public final class DesktopSmokeCheck {
    private record Desktop(SchedulerFrame frame, AppController app) { }

    private DesktopSmokeCheck() { }

    public static void main(String[] arguments) throws Exception {
        if (GraphicsEnvironment.isHeadless()) {
            throw new IllegalStateException("DesktopSmokeCheck requires a visible desktop; it was not executed.");
        }
        boolean workspaceTheme = List.of(arguments).contains("--workspace-theme");
        if (workspaceTheme || List.of(arguments).contains("--system-look")) {
            SwingUtilities.invokeAndWait(() -> {
                try {
                    if (workspaceTheme) { WorkspaceTheme.install(); }
                    else { UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName()); }
                } catch (ReflectiveOperationException | javax.swing.UnsupportedLookAndFeelException failure) {
                    throw new IllegalStateException(failure);
                }
            });
        }
        AtomicReference<Throwable> unexpected = new AtomicReference<>();
        Thread.UncaughtExceptionHandler previous = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread, failure) -> {
            unexpected.compareAndSet(null, failure);
            failure.printStackTrace(System.err);
        });
        Desktop desktop = null;
        TempDir temporary = new TempDir();
        try {
            desktop = edt(() -> create(temporary.path()));
            SchedulerFrame frame = desktop.frame();
            edt(() -> { checkEmptyToolbar(frame); return null; });
            exercise(desktop, temporary, unexpected);
            if (List.of(arguments).contains("--pacing")) { checkPacing(desktop); }
            if (List.of(arguments).contains("--watch")) { checkGuidedWatch(desktop); }
            if (List.of(arguments).contains("--watch-all")) { checkWatchAll(desktop); }
            if (List.of(arguments).contains("--highlights")) { checkHighlights(desktop); }
            if (List.of(arguments).contains("--input-preview")) { checkProcessPreview(desktop, unexpected); }
            if (List.of(arguments).contains("--arithmetic")) { checkArithmeticLesson(desktop, unexpected); }
            if (List.of(arguments).contains("--flow-preview")) {
                flowPreview(desktop, List.of(arguments).contains("--compact-preview"));
            }
            if (List.of(arguments).contains("--cpu-preview")) {
                cpuPreview(desktop, List.of(arguments).contains("--compact-preview"),
                        List.of(arguments).contains("--ram-preview"));
            }
            System.out.println("DESKTOP SMOKE PASS: single workspace, example menu, RR simulation, playback, "
                    + "comparison, history save/refresh/reopen, scenario file dialogs and an export dialog.");
            System.out.println("Limits: full error-dialog campaigns, keyboard-only use, visual layout review, "
                    + "classmate usability and packaged-JAR startup are not verified by this harness.");
        } finally {
            Desktop owned = desktop;
            if (owned != null) {
                edt(() -> {
                    owned.app().playback().clear();
                    for (Component component : descendants(owned.frame().getContentPane())) {
                        if (component instanceof SimulatorPanel simulator) {
                            simulator.stopTimer();
                        }
                    }
                    for (Window window : owned.frame().getOwnedWindows()) {
                        window.dispose();
                    }
                    owned.frame().dispose();
                    return null;
                });
            }
            try {
                temporary.close();
            } finally {
                Thread.setDefaultUncaughtExceptionHandler(previous);
            }
        }
    }

    private static void flowPreview(Desktop desktop, boolean compact) throws Exception {
        SimulationResult result = new SchedulerEngine().simulate(ExampleWorkloads.all().get(0).scenario(),
                AlgorithmType.RR);
        edt(() -> {
            desktop.app().editor().replaceWith(result.scenario(), null);
            desktop.app().acceptSimulation(result);
            desktop.frame().showTab(1);
            if (compact) { desktop.frame().setSize(1024, 700); }
            desktop.frame().toFront();
            desktop.frame().status("Round Robin at t=2: arrival P3, requeue P1, then dispatch P2.");
            desktop.app().playback().play();
            desktop.app().playback().tick();
            desktop.app().playback().tick();
            return null;
        });
        Thread.sleep(100);
        edt(() -> { desktop.app().playback().pause(); return null; });
        System.out.println("FLOW PREVIEW READY: F-01 RR at t=2, marker paused; window capture interval 20 seconds.");
        Thread.sleep(20_000);
    }

    private static void selectSpeed(Component simulator, PlaybackSpeed speed) {
        JComboBox<?> selector = (JComboBox<?>) find(simulator, component -> component instanceof JComboBox<?> combo
                && combo.getItemCount() > 0 && combo.getItemAt(0) instanceof PlaybackSpeed);
        selector.setSelectedItem(speed);
    }

    private static void checkPacing(Desktop desktop) throws Exception {
        SimulationResult result = new SchedulerEngine().simulate(ExampleWorkloads.all().get(0).scenario(),
                AlgorithmType.RR);
        Component simulator = desktop.frame().section(1);
        edt(() -> {
            Check.equal(PlaybackSpeed.HALF, desktop.app().playback().speed(), "default desktop speed is slow");
            desktop.app().acceptSimulation(result);
            desktop.frame().showTab(1);
            startSchedule(simulator);
            return null;
        });
        long atBoundary = awaitComponent(() -> desktop.app().playback().time() == 2 ? System.nanoTime() : null,
                "Round Robin boundary t=2");
        long nextTick = awaitComponent(() -> desktop.app().playback().time() == 3 ? System.nanoTime() : null,
                "next tick after three transfers");
        edt(() -> { button(simulator, "Pause").doClick(); return null; });
        long elapsedMillis = (nextTick - atBoundary) / 1_000_000L;
        Check.isTrue(elapsedMillis >= 2600, "scheduler waits for three transfers at t=2: " + elapsedMillis + " ms");
        System.out.println("PASS PLAYBACK PACE: t=2 to t=3 took " + elapsedMillis + " ms at the default speed.");
    }

    private static void checkWatchAll(Desktop desktop) throws Exception {
        Scenario scenario = new Scenario("Two process handoff",
                List.of(new ProcessSpec("P1", 0, 1), new ProcessSpec("P2", 0, 1)), 2);
        SimulationResult result = new SchedulerEngine().simulate(scenario, AlgorithmType.FCFS);
        Component simulator = desktop.frame().section(1);
        CpuMemoryPanel cpu = edt(() -> {
            desktop.app().acceptSimulation(result);
            desktop.frame().showTab(1);
            selectSpeed(simulator, PlaybackSpeed.HALF);
            button(simulator, "Play").doClick();
            return (CpuMemoryPanel) find(simulator, component -> component instanceof CpuMemoryPanel);
        });
        ProcessFlowPanel flow = edt(() -> (ProcessFlowPanel) find(simulator, component -> component instanceof ProcessFlowPanel));
        edt(() -> {
            Check.isTrue(flow.isShowing() && cpu.isShowing(), "both sections are on the same page");
            Check.isTrue(flow.getParent().getParent() == cpu.getParent().getParent(), "both sections share one scroll view");
            Check.isTrue(sectionIsAtTop(flow) && !sectionIsAtTop(cpu), "arrivals and dispatch are shown before CPU");
            Check.equal(List.of(EventType.ARRIVAL, EventType.ARRIVAL, EventType.DISPATCH),
                    flow.flowModel().transfers().stream().map(ProcessFlowModel.Transfer::eventType).toList(),
                    "initial transfer order");
            return null;
        });
        long fetch = awaitComponent(() -> sectionIsAtTop(cpu) && cpu.lessonSnapshot().stage() == Stage.FETCH
                && "P1".equals(cpu.lessonSnapshot().currentCpuId()) ? System.nanoTime() : null, "P1 instruction");
        long decode = awaitComponent(() -> sectionIsAtTop(cpu) && cpu.lessonSnapshot().stage() == Stage.DECODE
                ? System.nanoTime() : null, "P1 decode");
        long stageMillis = (decode - fetch) / 1_000_000L;
        Check.isTrue(stageMillis >= 1750, "guided default keeps Fetch visible for about 2 seconds");
        System.out.println("PASS CPU PACE: guided Fetch stayed visible for " + stageMillis + " ms.");
        edt(() -> {
            button(simulator, "Pause").doClick();
            Check.isFalse(cpu.isCycleRunning(), "Pause freezes instruction animation");
            Check.equal(Stage.DECODE, cpu.lessonSnapshot().stage(), "Decode remains visible");
            button(simulator, "Next").doClick();
            Check.equal(Stage.EXECUTE, cpu.lessonSnapshot().stage(), "Next shows Execute");
            button(simulator, "Previous").doClick();
            Check.equal(Stage.DECODE, cpu.lessonSnapshot().stage(), "Previous returns to Decode");
            Check.equal(0, desktop.app().playback().time(), "reviewing the CPU leaves scheduler time fixed");
            button(simulator, "Play").doClick();
            Check.equal(Stage.DECODE, cpu.lessonSnapshot().stage(), "Play resumes the same stage");
            Check.isTrue(cpu.isCycleRunning(), "Play resumes animation");
            return null;
        });
        awaitComponent(() -> sectionIsAtTop(flow) && flow.flowModel().time() == 1 ? flow : null, "P1 to P2 handoff");
        edt(() -> {
            Check.equal(List.of(EventType.COMPLETION, EventType.DISPATCH),
                    flow.flowModel().transfers().stream().map(ProcessFlowModel.Transfer::eventType).toList(),
                    "P1 completion is shown before P2 dispatch");
            return null;
        });
        awaitComponent(() -> sectionIsAtTop(cpu) && cpu.lessonSnapshot().stage() == Stage.FETCH
                && "P2".equals(cpu.lessonSnapshot().currentCpuId()) ? cpu : null, "P2 instruction");
        awaitComponent(() -> desktop.app().playback().time() == 2 ? flow : null, "final clock boundary");
        edt(() -> {
            Check.isTrue(sectionIsAtTop(flow), "completion shows Process Flow immediately");
            Check.equal(2, flow.flowModel().completed().size(), "both processes are completed");
            Check.isFalse(flow.hasPendingTransfers(), "completion stops transfer animation immediately");
            Check.isFalse(cpu.isCycleRunning(), "completion stops CPU animation immediately");
            for (String labelText : List.of("Play", "Pause")) {
                Component control = find(simulator, component -> component instanceof JButton button
                        && labelText.equals(button.getText()));
                Check.isFalse(control.isEnabled(), labelText + " is disabled at completion");
            }
            Check.isTrue(descendants(simulator).stream().anyMatch(component -> component instanceof JLabel label
                    && "All processes completed at t=2.".equals(label.getText())), "completion message is immediate");
            return null;
        });
        Thread.sleep(1300); // Past the former final-transfer replay and reading hold.
        edt(() -> {
            Check.equal(PlaybackState.FINISHED, desktop.app().playback().state(), "playback stays finished");
            Check.equal(2, desktop.app().playback().time(), "final clock does not advance");
            Check.isFalse(flow.hasPendingTransfers() || cpu.isCycleRunning(), "animation stays stopped");
            button(simulator, "Previous").doClick();
            Check.equal(1, desktop.app().playback().time(), "Previous from finish returns to the last running unit");
            Check.equal(Stage.WRITE_BACK, cpu.lessonSnapshot().stage(), "last instruction write-back is open");
            Check.equal("P2", cpu.lessonSnapshot().currentCpuId(), "the previous process is restored");
            button(simulator, "Next").doClick();
            Check.equal(2, desktop.app().playback().time(), "Next commits the last unit");
            Check.isTrue(sectionIsAtTop(flow), "Next returns to completed Process Flow");
            return null;
        });
        System.out.println("PASS GUIDED PLAY: paused and resumed Decode, stopped all animation at the final boundary, and reviewed completion with Previous and Next.");
    }

    private static void checkHighlights(Desktop desktop) throws Exception {
        Scenario scenario = new Scenario("Long workload highlights",
                List.of(new ProcessSpec("P1", 10000, 1000), new ProcessSpec("P2", 10000, 1)), 2);
        SimulationResult result = new SchedulerEngine().simulate(scenario, AlgorithmType.FCFS);
        Component simulator = desktop.frame().section(1);
        CpuMemoryPanel cpu = edt(() -> {
            desktop.app().acceptSimulation(result);
            desktop.frame().showTab(1);
            selectSpeed(simulator, PlaybackSpeed.TEN);
            button(simulator, "Watch Highlights").doClick();
            return (CpuMemoryPanel) find(simulator, component -> component instanceof CpuMemoryPanel);
        });
        awaitComponent(() -> sectionIsAtTop(cpu) && cpu.lessonSnapshot().time() == 10000
                && "P1".equals(cpu.lessonSnapshot().currentCpuId()) ? cpu : null, "P1 after the idle jump");
        try {
            awaitComponent(() -> sectionIsAtTop(cpu) && cpu.lessonSnapshot().time() == 11000
                    && "P2".equals(cpu.lessonSnapshot().currentCpuId()) ? cpu : null, "P2 after the long CPU burst jump");
        } catch (AssertionError failure) {
            failure.addSuppressed(new AssertionError(edt(() -> "Clock: " + desktop.app().playback().time()
                    + ", CPU stage: " + cpu.lessonSnapshot().stage() + ", CPU section at top: " + sectionIsAtTop(cpu))));
            throw failure;
        }
        ProcessFlowPanel flow = edt(() -> (ProcessFlowPanel) find(simulator, component -> component instanceof ProcessFlowPanel));
        awaitComponent(() -> sectionIsAtTop(flow) && flow.flowModel().time() == 11001
                && flow.flowModel().completed().size() == 2
                && descendants(simulator).stream().anyMatch(component -> component instanceof JLabel label
                        && "All processes completed at t=11001.".equals(label.getText()))
                ? flow : null, "highlights completion");
        System.out.println("PASS HIGHLIGHTS: skipped 10,000 idle units, showed P1 at t=10000 and P2 at t=11000, and returned to Process Flow at t=11001.");
    }

    private static void checkProcessPreview(Desktop desktop, AtomicReference<Throwable> unexpected) throws Exception {
        edt(() -> {
            desktop.app().editor().replaceWith(Scenario.empty(), null);
            Component frame = desktop.frame().getContentPane();
            if (!button(frame, "Load Example").isShowing()) {
                button(desktop.frame().section(1), "Setup").doClick();
            }
            JComboBox<?> examples = (JComboBox<?>) find(frame, component -> component instanceof JComboBox<?> combo
                    && combo.getItemCount() > 0 && "Textbook example".equals(combo.getItemAt(0)));
            examples.setSelectedItem("Increment a memory value");
            button(frame, "Load Example").doClick();
            Check.equal(List.of(new ProcessSpec("P1", 0, 3)), desktop.app().editor().processes(), "example loaded");
            desktop.frame().setSize(1024, 700);
            button(frame, "Processes").doClick();
            desktop.frame().validate();
            Component processes = desktop.frame().section(0);
            JTable table = (JTable) find(processes, component -> component instanceof JTable);
            JLabel preview = (JLabel) find(processes, component -> component instanceof JLabel label
                    && "Instruction preview".equals(label.getAccessibleContext().getAccessibleName()));
            JTextField burst = (JTextField) find(processes, component -> component instanceof JTextField field
                    && "Burst time".equals(field.getAccessibleContext().getAccessibleName()));
            table.setRowSelectionInterval(0, 0);
            Check.isTrue(preview.isShowing() && preview.getVisibleRect().height == preview.getHeight(),
                    "preview is visible in the compact window");
            Check.isTrue(preview.getText().contains("Update row 1")
                    && preview.getText().contains("LOAD → ADD → STORE")
                    && preview.getText().contains("Finish: X = 11, ACC = 11"), "three-instruction preview");
            burst.setText("2");
            Check.isTrue(preview.getText().contains("Finish: X = 10, ACC = 11"), "typing updates the prediction");
            burst.setText("0");
            Check.equal("Enter a burst from 1 to 1000.", preview.getText(), "invalid burst clears predicted values");
            burst.setText("1000");
            Check.isTrue(preview.getText().contains("333 × (LOAD → ADD → STORE)")
                    && preview.getText().contains("Finish: X = 343, ACC = 343"), "long burst uses a compact summary");
            button(processes, "Clear Form").doClick();
            burst.setText("5");
            Check.isTrue(preview.getText().contains("New process in row 2")
                    && preview.getText().contains("Finish: X = 21, ACC = 22"), "new row uses the next memory value");
            Component simulator = desktop.frame().section(1);
            JComboBox<?> algorithm = (JComboBox<?>) find(simulator, component -> component instanceof JComboBox<?> combo
                    && combo.getItemCount() > 0 && combo.getItemAt(0) instanceof AlgorithmType);
            algorithm.setSelectedItem(AlgorithmType.FCFS);
            button(simulator, "Run Simulation").doClick();
            return null;
        });
        awaitIdle(desktop, unexpected);
        edt(() -> {
            Component simulator = desktop.frame().section(1);
            button(simulator, "Skip to End").doClick();
            button(simulator, "CPU & Memory").doClick();
            CpuMemoryPanel cpu = (CpuMemoryPanel) find(simulator, component -> component instanceof CpuMemoryPanel);
            JComboBox<?> selector = (JComboBox<?>) find(cpu, component -> component instanceof JComboBox<?>);
            selector.setSelectedItem("P1");
            Check.equal(11, cpu.lessonSnapshot().selected().dataValue(), "actual final X matches the preview");
            Check.equal(11, cpu.lessonSnapshot().selected().r0(), "actual final ACC matches the preview");
            return null;
        });
        System.out.println("PASS INPUT PREVIEW: EX-7 loads from the toolbar; compact preview updates while typing and matches final X=11, ACC=11.");
        edt(() -> {
            desktop.frame().showTab(0);
            Component processes = desktop.frame().section(0);
            button(processes, "Clear Form").doClick();
            checkFreshProcessForm(desktop, "P2");
            button(processes, "Add").doClick();
            checkFreshProcessForm(desktop, "P3");
            JTable table = (JTable) find(processes, component -> component instanceof JTable);
            table.setRowSelectionInterval(0, 0);
            button(processes, "Delete").doClick();
            Check.equal(List.of(new ProcessSpec("P2", 0, 1)), desktop.app().editor().processes(), "remaining row");
            checkFreshProcessForm(desktop, "P3");
            return null;
        });
        startMenu(desktop, "File", "New Scenario");
        clickDialog(desktop, "Unsaved Changes", "Don't Save");
        awaitIdle(desktop, unexpected);
        edt(() -> {
            Check.isTrue(desktop.app().editor().processes().isEmpty(), "scenario reset clears the list");
            checkFreshProcessForm(desktop, "P1");
            return null;
        });
        System.out.println("PASS PROCESS FORM: Add, Delete and New Scenario refresh the suggested fields.");
    }

    private static void checkArithmeticLesson(Desktop desktop, AtomicReference<Throwable> unexpected) throws Exception {
        Component simulator = desktop.frame().section(1);
        edt(() -> {
            desktop.app().editor().replaceWith(Scenario.empty(), null);
            desktop.frame().showTab(1);
            JButton tools = button(simulator, "Tools");
            if (!tools.isShowing()) { button(simulator, "Setup").doClick(); }
            tools.doClick();
            var menu = MenuSelectionManager.defaultManager().getSelectedPath();
            JPopupMenu popup = (JPopupMenu) menu[0];
            for (Component item : popup.getComponents()) {
                if (item instanceof JMenuItem entry && "Arithmetic lesson".equals(entry.getText())) {
                    entry.doClick();
                    break;
                }
            }
            MenuSelectionManager.defaultManager().clearSelectedPath();
            Component panel = desktop.frame().section(5);
            Check.isTrue(panel.isShowing(), "Tools opens the arithmetic form");
            JTextField first = (JTextField) find(panel, c -> c instanceof JTextField input
                    && "First number".equals(input.getAccessibleContext().getAccessibleName()));
            JTextField second = (JTextField) find(panel, c -> c instanceof JTextField input
                    && "Second number".equals(input.getAccessibleContext().getAccessibleName()));
            first.setText("7.5");
            button(panel, "Run lesson").doClick();
            Check.isTrue(desktop.app().editor().processes().isEmpty(), "invalid input leaves the workspace alone");
            Check.isTrue(descendants(panel).stream().anyMatch(c -> c instanceof JLabel note
                    && note.getText().startsWith("First number must")), "invalid input explains the allowable numbers");
            first.setText("7");
            second.setText("12");
            ((JComboBox<?>) find(panel, c -> c instanceof JComboBox<?>)).setSelectedItem("Subtract (−)");
            button(panel, "Run lesson").doClick();
            return null;
        });
        awaitIdle(desktop, unexpected);
        SimulationResult result = edt(() -> desktop.app().simulation().orElseThrow());
        Check.equal(new ArithmeticLesson(Operation.SUB, 7, 12), result.scenario().processes().get(0).arithmetic(),
                "simulation uses the form's operands and operation");
        CpuMemoryPanel cpu = edt(() -> {
            selectSpeed(simulator, PlaybackSpeed.QUADRUPLE);
            button(simulator, "Play").doClick();
            return (CpuMemoryPanel) find(simulator, c -> c instanceof CpuMemoryPanel);
        });
        awaitComponent(() -> sectionIsAtTop(cpu) && cpu.lessonSnapshot().time() == 1
                && cpu.lessonSnapshot().stage() == Stage.EXECUTE ? cpu : null, "SUB Execute stage");
        awaitComponent(() -> desktop.app().playback().state() == PlaybackState.FINISHED ? simulator : null,
                "arithmetic result at completion");
        edt(() -> {
            Check.isTrue(descendants(simulator).stream().anyMatch(c -> c instanceof JLabel label
                    && label.getText() != null && label.getText().contains("Result -5 stored in RAM X.")),
                    "completion shows the final result");
            return null;
        });
        var entry = desktop.app().saveToHistory(result);
        Check.equal(result.scenario(), desktop.app().reopen(entry).scenario(), "history keeps arithmetic inputs");
        System.out.println("PASS ARITHMETIC: Tools form rejects decimals, guided SUB reaches Execute, completion shows -5, and history preserves the inputs.");
    }

    private static void checkGuidedWatch(Desktop desktop) throws Exception {
        SimulationResult result = new SchedulerEngine().simulate(ExampleWorkloads.all().get(0).scenario(),
                AlgorithmType.RR);
        Component simulator = desktop.frame().section(1);
        CpuMemoryPanel cpu = edt(() -> {
            desktop.app().acceptSimulation(result);
            desktop.frame().showTab(1);
            selectSpeed(simulator, PlaybackSpeed.NORMAL);
            button(simulator, "Watch Process").doClick();
            return (CpuMemoryPanel) find(simulator, component -> component instanceof CpuMemoryPanel);
        });
        awaitComponent(() -> sectionIsAtTop(cpu) && cpu.lessonSnapshot().stage() == Stage.FETCH ? cpu : null,
                "P1 dispatch and fetch");
        awaitComponent(() -> desktop.app().playback().time() == 2 && !sectionIsAtTop(cpu)
                && desktop.app().playback().snapshot().readyQueue().contains("P1") ? cpu : null,
                "P1 requeue and return to Process Flow");
        awaitComponent(() -> desktop.app().playback().time() == 5 && sectionIsAtTop(cpu)
                && cpu.lessonSnapshot().selected().processId().equals("P1") ? cpu : null, "P1 resume");
        edt(() -> {
            button(simulator, "Pause Follow").doClick();
            Check.isTrue(!cpu.isCycleRunning(), "pause follow stops CPU motion");
            return null;
        });
        System.out.println("PASS GUIDED WATCH: P1 enters CPU at t=0, requeues at t=2, resumes at t=5, and pauses.");
        ProcessFlowPanel flow = edt(() -> {
            while (desktop.app().playback().time() < 9) {
                Check.isTrue(desktop.app().playback().step(), "advance to P1's last CPU unit");
            }
            button(simulator, "Watch Process").doClick();
            return (ProcessFlowPanel) find(simulator, component -> component instanceof ProcessFlowPanel);
        });
        awaitComponent(() -> sectionIsAtTop(cpu) && cpu.lessonSnapshot().stage() == Stage.FETCH ? cpu : null,
                "P1's final instruction");
        awaitComponent(() -> desktop.app().playback().time() == 10 && sectionIsAtTop(flow)
                && !sectionIsAtTop(cpu) && flow.flowModel().completed().stream()
                        .anyMatch(process -> process.processId().equals("P1"))
                && descendants(simulator).stream().anyMatch(component -> component instanceof JLabel label
                        && "P1 completed at t=10.".equals(label.getText())) ? flow : null,
                "return to Process Flow with P1 in Completed");
        System.out.println("PASS GUIDED COMPLETION: after P1's last CPU unit, Process Flow displays P1 under Completed at t=10.");
    }

    private static void checkCpuLesson(Desktop desktop, Component simulator) {
        startSchedule(simulator);
        button(simulator, "CPU & Memory").doClick();
        Check.equal(PlaybackState.PAUSED, desktop.app().playback().state(), "lesson entry pauses scheduler");
        CpuMemoryPanel cpu = (CpuMemoryPanel) find(simulator, c -> c instanceof CpuMemoryPanel);
        Check.isFalse(button(cpu, "Play cycle").isShowing(), "CPU controls are collapsed");
        button(cpu, "CPU Options").doClick();
        Check.isTrue(button(cpu, "Play cycle").isShowing(), "CPU Options reveals cycle controls");
        for (int i = 1; i <= 5; i++) {
            button(cpu, "Step Instruction Stage").doClick();
            Check.equal(Stage.values()[i], cpu.lessonSnapshot().stage(), "real lesson stage");
            Check.equal(0, desktop.app().playback().time(), "micro-step leaves scheduler time fixed");
        }
        Check.equal(10, cpu.lessonSnapshot().registers().r0(), "LOAD result in actual lesson");
        button(simulator, "Step Scheduler").doClick();
        Check.equal(Stage.BEFORE, cpu.lessonSnapshot().stage(), "scheduler step resets lesson");
        for (int i = 0; i < 5; i++) { button(cpu, "Step Instruction Stage").doClick(); }
        Check.equal(11, cpu.lessonSnapshot().registers().r0(), "ADD result in actual lesson");
        button(simulator, "Step Scheduler").doClick();
        JComboBox<?> selector = (JComboBox<?>) find(cpu, c -> c instanceof JComboBox<?>);
        selector.setSelectedItem("P1");
        JButton disabledStep = (JButton) find(cpu,
                c -> c instanceof JButton b && b.getText().equals("Step Instruction Stage"));
        Check.isFalse(disabledStep.isEnabled(), "ready saved process cannot execute");
        Check.equal(4104, cpu.lessonSnapshot().registers().pc(), "P1 saved PC after quantum");
        selector.setSelectedItem("Follow CPU");
        Check.equal("P2", cpu.lessonSnapshot().selected().processId(), "follows newly dispatched process");
        for (int i = 0; i < 3; i++) { button(simulator, "Step Scheduler").doClick(); }
        Check.equal(5, desktop.app().playback().time(), "P1 returns at five");
        for (int i = 0; i < 4; i++) { button(cpu, "Step Instruction Stage").doClick(); }
        Check.equal(Stage.MEMORY, cpu.lessonSnapshot().stage(), "STORE memory phase");
        String storeMessage = "RAM still holds 10. When the scheduler advances, RAM will hold 11.";
        JLabel storeExplanation = (JLabel) find(cpu, component -> component instanceof JLabel label
                && label.getText() != null && label.getText().contains(storeMessage));
        Check.isTrue(storeExplanation.isShowing(), "STORE explains when the RAM preview takes effect");
        JTable ram = (JTable) find(cpu, c -> c instanceof JTable table && table.getColumnCount() == 4
                && table.getColumnName(2).equals("Committed at t"));
        Check.equal(10, ram.getValueAt(0, 2), "committed RAM table value");
        Check.equal(11, ram.getValueAt(0, 3), "RAM preview table value");
        button(cpu, "Step Instruction Stage").doClick();
        Check.equal(Stage.WRITE_BACK, cpu.lessonSnapshot().stage(), "STORE write-back phase");
        Check.isTrue(storeExplanation.getText().contains(storeMessage), "STORE keeps the explanation at write-back");
        button(simulator, "Step Scheduler").doClick();
        Check.equal(11, cpu.lessonSnapshot().selected().dataValue(), "scheduler commits STORE");
        button(simulator, "Reset").doClick();
        button(cpu, "Play cycle").doClick();
        Check.isTrue(cpu.isCycleRunning(), "real lesson autoplay timer started");
        button(simulator, "Process Flow").doClick();
        Check.isFalse(cpu.isCycleRunning(), "leaving the CPU section stops manual animation");
        button(cpu, "Hide CPU Options").doClick();
        System.out.println("PASS CPU LESSON GUI: entry pauses scheduler; five LOAD stages; ADD; RR saved-context "
                + "inspection; STORE explains RAM 10 and preview 11 at Memory Access and Write-back; "
                + "Scheduler Step commits; hidden timer stops.");
    }

    private static void cpuPreview(Desktop desktop, boolean compact, boolean ramPreview) throws Exception {
        SimulationResult result = new SchedulerEngine().simulate(ExampleWorkloads.all().get(0).scenario(),
                AlgorithmType.RR);
        edt(() -> {
            desktop.app().editor().replaceWith(result.scenario(), null);
            SimulatorPanel simulator = (SimulatorPanel) desktop.frame().section(1);
            simulator.selectAlgorithm(result.algorithm());
            desktop.app().acceptSimulation(result);
            desktop.frame().showTab(1);
            var workArea = GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds();
            desktop.frame().setSize(Math.min(compact ? 1024 : 1280, workArea.width),
                    Math.min(compact ? 700 : 900, workArea.height));
            desktop.frame().setLocation(workArea.x + (workArea.width - desktop.frame().getWidth()) / 2,
                    workArea.y + (workArea.height - desktop.frame().getHeight()) / 2);
            button(simulator, "CPU & Memory").doClick();
            for (int i = 0; i < 5; i++) { desktop.app().playback().step(); }
            CpuMemoryPanel cpu = (CpuMemoryPanel) find(simulator, c -> c instanceof CpuMemoryPanel);
            for (int i = 0; i < 4; i++) { button(cpu, "Step Instruction Stage").doClick(); }
            if (ramPreview) {
                JTabbedPane dataViews = (JTabbedPane) find(cpu,
                        c -> c instanceof JTabbedPane pane && pane.indexOfTab("RAM & Contexts") >= 0);
                dataViews.setSelectedIndex(dataViews.indexOfTab("RAM & Contexts"));
                JTabbedPane memoryViews = (JTabbedPane) find(cpu,
                        c -> c instanceof JTabbedPane pane && pane.indexOfTab("Data RAM") >= 0);
                memoryViews.setSelectedIndex(memoryViews.indexOfTab("Data RAM"));
            }
            desktop.frame().validate();
            desktop.frame().status("CPU lesson: P1 STORE at t=5; committed X=10, cycle preview X=11.");
            desktop.frame().toFront();
            return null;
        });
        Thread.sleep(150);
        edt(() -> {
            CpuMemoryPanel cpu = (CpuMemoryPanel) find(desktop.frame().section(1), c -> c instanceof CpuMemoryPanel);
            cpu.stopCycle();
            return null;
        });
        System.out.println("CPU PREVIEW READY: F-01 RR t=5 STORE Memory Access; window capture interval 20 seconds.");
        Thread.sleep(20_000);
    }

    private static Desktop create(Path root) {
        DataDirectory data = new DataDirectory(root);
        AppLog log = new AppLog(data.logs());
        SchedulerEngine engine = new SchedulerEngine();
        AppController app = new AppController(new ScenarioEditor(), new PlaybackController(), engine,
                new ComparisonService(engine), new ScenarioFileStore(), new ResultExporter(),
                new HistoryStore(data.history(), log), log, Clock.systemDefaultZone());
        SchedulerFrame frame = new SchedulerFrame(app, data, log);
        frame.setVisible(true);
        Check.isTrue(frame.section(1).isShowing(), "simulator is visible on launch");
        Check.isTrue(!frame.section(0).isShowing(), "tools are closed on launch");
        return new Desktop(frame, app);
    }

    private static void checkEmptyToolbar(SchedulerFrame frame) {
        Component simulator = frame.section(1);
        Component run = find(simulator, component -> component instanceof JButton button
                && "Run Simulation".equals(button.getText()));
        Check.isTrue(run.isShowing() && !run.isEnabled(), "run stays visible and disabled during empty setup");
        for (String label : List.of("Play", "Pause", "Next", "Previous", "CPU & Memory")) {
            Component hidden = find(simulator, component -> component instanceof JButton button
                    && label.equals(button.getText()));
            Check.isFalse(hidden.isShowing(), label + " is hidden before a run");
        }
        button(simulator, "Tools").doClick();
        var toolsMenu = MenuSelectionManager.defaultManager().getSelectedPath();
        Check.isTrue(toolsMenu.length > 0 && toolsMenu[0] instanceof JPopupMenu, "Tools opens its menu");
        JPopupMenu popup = (JPopupMenu) toolsMenu[0];
        JMenuItem compare = (JMenuItem) find(popup, component -> component instanceof JMenuItem item
                && "Compare".equals(item.getText()));
        compare.doClick();
        MenuSelectionManager.defaultManager().clearSelectedPath();
        Check.isTrue(frame.section(2).isShowing(), "Tools menu opens Compare in the drawer");
        frame.showTab(1);
        System.out.println("PASS SETUP TOOLBAR: starts with Run and Tools visible, then opens Compare from Tools.");
    }

    private static void exercise(Desktop desktop, TempDir temporary, AtomicReference<Throwable> unexpected)
            throws Exception {
        for (int index = 0; index < 5; index++) {
            int selected = index;
            edt(() -> {
                desktop.frame().showTab(selected);
                Check.isTrue(desktop.frame().section(selected).isShowing(), "visible workspace section " + selected);
                Check.isTrue(desktop.frame().section(1).isShowing(), "simulator stays on screen");
                return null;
            });
        }
        System.out.println("PASS GUI: simulator and four workspace tools display.");
        edt(() -> {
            button(desktop.frame().getContentPane(), "Load Example").doClick();
            Check.equal(3, desktop.app().editor().processes().size(), "EX-1 input count");
            Check.equal("Textbook example", desktop.app().editor().name(), "EX-1 name");
            checkFreshProcessForm(desktop, "P4");
            desktop.frame().showTab(1);
            Component panel = desktop.frame().section(1);
            JComboBox<?> algorithm = (JComboBox<?>) find(panel,
                    c -> c instanceof JComboBox<?> combo && combo.getItemCount() == 3
                            && combo.getItemAt(0) instanceof AlgorithmType);
            algorithm.setSelectedItem(AlgorithmType.RR);
            button(panel, "Run Simulation").doClick();
            return null;
        });
        awaitIdle(desktop, unexpected);
        edt(() -> {
            SimulationResult result = desktop.app().simulation().orElseThrow();
            Check.equal(AlgorithmType.RR, result.algorithm(), "RR action selected");
            Check.equal(10, result.makespan(), "F-01 makespan");
            Check.equal(10L, result.summary().totalWaiting(), "F-01 waiting total");
            Check.equal(3L, result.summary().totalResponse(), "F-01 response total");
            JTable metrics = (JTable) find(desktop.frame().section(1),
                    c -> c instanceof JTable table && table.getModel() instanceof MetricsTableModel);
            Check.equal(3, metrics.getRowCount(), "result table count");
            Check.equal(4, metrics.getValueAt(0, 6), "P1 literal waiting cell");
            Check.equal(2, metrics.getValueAt(2, 7), "P3 literal response cell");
            Component simulator = desktop.frame().section(1);
            JLabel showing = (JLabel) find(simulator,
                    c -> c instanceof JLabel label && label.getText() != null
                            && label.getText().startsWith("Showing:"));
            Check.isTrue(showing.isShowing() && showing.getHeight() > 0, "result attribution remains visible");
            GanttChartPanel timeline = (GanttChartPanel) find(simulator, c -> c instanceof GanttChartPanel);
            Check.isTrue(timeline.getPreferredSize().width > 500, "the first timeline fits before its section is opened");
            desktop.frame().setSize(1024, 700);
            desktop.frame().validate();
            Check.isFalse(button(simulator, "Run Simulation").isShowing(), "setup collapses after a run");
            Check.isFalse(button(simulator, "Watch Highlights").isShowing(), "advanced playback starts collapsed");
            button(simulator, "Setup").doClick();
            desktop.frame().validate();
            Check.isTrue(button(simulator, "Run Simulation").isShowing(), "Setup reveals Run");
            button(simulator, "Hide Setup").doClick();
            button(simulator, "More Playback").doClick();
            desktop.frame().validate();
            Check.isTrue(button(simulator, "Watch Highlights").isShowing(), "More Playback reveals Highlights");
            button(simulator, "Hide Playback Options").doClick();
            desktop.frame().validate();
            for (String control : List.of("Setup", "Play", "Pause", "Previous", "Next", "Timeline and Results")) {
                JButton button = (JButton) find(simulator, component -> component instanceof JButton key
                        && control.equals(key.getText()));
                var bounds = button.getVisibleRect();
                Check.isTrue(button.isShowing() && bounds.width > 0 && bounds.width == button.getWidth()
                                && bounds.height > 0 && bounds.height == button.getHeight(),
                        control + " fits at 1024 pixels");
            }
            System.out.println("PASS ACTIVE TOOLBAR: setup, playback, guides and shortcuts fit at 1024 pixels.");
            ProcessFlowPanel flow = (ProcessFlowPanel) find(simulator, c -> c instanceof ProcessFlowPanel);
            Check.isTrue(sectionIsAtTop(flow), "process flow is the default visualization");
            button(simulator, "Step Scheduler").doClick();
            button(simulator, "Step Scheduler").doClick();
            Check.equal(2, desktop.app().playback().time(), "two real Step actions");
            Check.equal(List.of("P3", "P1"), desktop.app().playback().snapshot().readyQueue(), "boundary queue");
            Check.equal(List.of("P3", "P1"), flow.flowModel().ready().stream()
                    .map(scheduler.model.ProcessStatus::processId).toList(), "visible flow queue");
            JCheckBox animation = (JCheckBox) find(flow,
                    c -> c instanceof JCheckBox box && box.getText().equals("Animate transfers"));
            animation.doClick();
            Check.isFalse(flow.hasPendingTransfers(), "motion-off settles markers");
            animation.doClick();
            button(flow, "Replay transfers").doClick();
            Check.isTrue(flow.hasPendingTransfers(), "current events can replay");
            button(simulator, "Timeline and Results").doClick();
            Check.isFalse(flow.hasPendingTransfers(), "leaving Process Flow stops manual animation");
            button(simulator, "Process Flow").doClick();
            button(simulator, "Skip to End").doClick();
            Check.isFalse(flow.hasPendingTransfers(), "skip settles flow");
            Check.equal(PlaybackState.FINISHED, desktop.app().playback().state(), "skip state");
            Check.equal(10, desktop.app().playback().time(), "skip time");
            button(simulator, "Reset").doClick();
            Check.equal(PlaybackState.READY, desktop.app().playback().state(), "reset state");
            Check.equal(0, flow.flowModel().time(), "reset restores flow time");
            startSchedule(simulator);
            Check.equal(PlaybackState.PLAYING, desktop.app().playback().state(), "play state");
            button(simulator, "Pause").doClick();
            Check.equal(PlaybackState.PAUSED, desktop.app().playback().state(), "pause state");
            checkCpuLesson(desktop, simulator);
            button(simulator, "Save to History").doClick();
            return null;
        });
        awaitIdle(desktop, unexpected);
        edt(() -> {
            Check.equal(1, desktop.app().history().size(), "simulation saved through button");
            desktop.frame().showTab(2);
            button(desktop.frame().section(2), "Compare All Algorithms").doClick();
            return null;
        });
        awaitIdle(desktop, unexpected);
        edt(() -> {
            var comparison = desktop.app().comparison().orElseThrow();
            Check.equal(12L, comparison.results().get(AlgorithmType.FCFS).summary().totalWaiting(), "FCFS total");
            Check.equal(10L, comparison.results().get(AlgorithmType.SJF).summary().totalWaiting(), "SJF total");
            Check.equal(3L, comparison.results().get(AlgorithmType.RR).summary().totalResponse(), "RR response");
            List<Component> charts = descendants(desktop.frame().section(2)).stream()
                    .filter(component -> component instanceof GanttChartPanel).toList();
            Check.equal(3, charts.size(), "three comparison timelines");
            Check.equal(1L, charts.stream().map(chart -> chart.getPreferredSize().width).distinct().count(),
                    "comparison timelines share a time scale");
            button(desktop.frame().section(2), "Save to History").doClick();
            return null;
        });
        awaitIdle(desktop, unexpected);
        edt(() -> {
            Check.equal(2, desktop.app().history().size(), "both run kinds saved");
            desktop.frame().showTab(3);
            button(desktop.frame().section(3), "Refresh").doClick();
            return null;
        });
        awaitIdle(desktop, unexpected);
        edt(() -> {
            Component reports = desktop.frame().section(3);
            JTable history = (JTable) find(reports, c -> c instanceof JTable table
                    && table.getModel() instanceof HistoryTableModel);
            Check.equal(2, history.getRowCount(), "history table rows after disk refresh");
            processField(desktop, "Process ID").setText("Draft");
            history.setRowSelectionInterval(0, 0);
            button(reports, "Open Selected").doClick();
            return null;
        });
        awaitIdle(desktop, unexpected);
        edt(() -> { checkFreshProcessForm(desktop, "P4"); return null; });
        System.out.println("PASS GUI: EX-1 -> RR run/result cells -> step/boundary queue -> end/reset/play/pause "
                + "-> compare -> both history saves -> refresh -> reopen/recalculate.");
        checkFiles(desktop, temporary);
        checkFileDialogs(desktop, temporary, unexpected);
        Throwable failure = unexpected.get();
        if (failure != null) {
            throw new AssertionError("Uncaught desktop error", failure);
        }
    }

    private static void checkFiles(Desktop desktop, TempDir temporary) throws Exception {
        var scenario = edt(() -> desktop.app().editor().snapshot());
        SimulationResult result = edt(() -> desktop.app().simulation().orElseThrow());
        var comparison = edt(() -> desktop.app().comparison().orElseThrow());
        Path scenarioFile = temporary.resolve("saved-scenario.csv");
        desktop.app().saveScenario(scenario, scenarioFile);
        Check.equal(scenario, desktop.app().loadScenario(scenarioFile).scenario(), "scenario file round trip");
        Path results = temporary.resolve("results.csv");
        Path events = temporary.resolve("events.txt");
        Path comparisons = temporary.resolve("comparison.csv");
        desktop.app().exportResults(result, results);
        desktop.app().exportEventLog(result, events);
        desktop.app().exportComparison(comparison, comparisons);
        Check.isTrue(Files.readString(results).contains("average_waiting_time,3.3333\r\n"), "results export");
        Check.isTrue(Files.readString(events).contains("[t=10]\r\n"), "event export");
        Check.isTrue(Files.readString(comparisons).contains("RR,3.3333,6.6667,1.0000,"), "comparison export");
        System.out.println("PASS CONTROLLER I/O ONLY: temporary scenario round trip and all three export formats. "
                + "File chooser dialogs were not exercised.");
    }

    private static void checkFileDialogs(Desktop desktop, TempDir temporary,
                                         AtomicReference<Throwable> unexpected) throws Exception {
        Path firstSave = temporary.resolve("pending-name-save.csv");
        setPendingName(desktop, "Name entered before Save");
        startMenu(desktop, "File", "Save Scenario");
        JFileChooser chooser = awaitChooser(desktop);
        approve(chooser, temporary.resolve("pending-name-save"));
        awaitIdle(desktop, unexpected);
        edt(() -> {
            Check.equal(firstSave, desktop.app().editor().file().orElseThrow(), "automatic CSV extension");
            Check.isFalse(desktop.app().editor().isDirty(), "saved dirty flag");
            Check.equal("Name entered before Save", desktop.app().editor().name(), "pending name flushed");
            return null;
        });
        Check.equal("Name entered before Save", desktop.app().loadScenario(firstSave).scenario().name(),
                "saved pending name on disk");

        setPendingName(desktop, "Saved before Open continues");
        edt(() -> { processField(desktop, "Process ID").setText("Draft"); return null; });
        startMenu(desktop, "File", "Open Scenario...");
        clickDialog(desktop, "Unsaved Changes", "Save");
        chooser = awaitChooser(desktop);
        Check.equal("Saved before Open continues", desktop.app().loadScenario(firstSave).scenario().name(),
                "Save completed before Open chooser appeared");
        Path other = temporary.resolve("saved-scenario.csv");
        approve(chooser, other);
        awaitIdle(desktop, unexpected);
        edt(() -> {
            Check.equal("Textbook example", desktop.app().editor().name(), "Open applied chosen scenario");
            Check.equal(other, desktop.app().editor().file().orElseThrow(), "Open applied file path");
            Check.isFalse(desktop.app().editor().isDirty(), "Open cleared dirty");
            checkFreshProcessForm(desktop, "P4");
            return null;
        });

        var beforeCancel = edt(() -> desktop.app().editor().snapshot());
        edt(() -> { processField(desktop, "Process ID").setText("KeepDraft"); return null; });
        startMenu(desktop, "File", "Open Scenario...");
        JFileChooser cancelled = awaitChooser(desktop);
        edt(() -> { cancelled.cancelSelection(); return null; });
        awaitIdle(desktop, unexpected);
        Check.equal(beforeCancel, edt(() -> desktop.app().editor().snapshot()), "chooser Cancel preserves scenario");
        Check.equal("KeepDraft", edt(() -> processField(desktop, "Process ID").getText()), "chooser Cancel preserves draft ID");

        setPendingName(desktop, "Keep unsaved after Cancel");
        startMenu(desktop, "File", "Open Scenario...");
        clickDialog(desktop, "Unsaved Changes", "Cancel");
        awaitIdle(desktop, unexpected);
        edt(() -> {
            Check.equal("Keep unsaved after Cancel", desktop.app().editor().name(), "unsaved Cancel preserves name");
            Check.isTrue(desktop.app().editor().isDirty(), "unsaved Cancel preserves dirty");
            Check.equal(other, desktop.app().editor().file().orElseThrow(), "unsaved Cancel preserves path");
            return null;
        });

        String oldBytes = Files.readString(other);
        startMenu(desktop, "File", "Save Scenario As...");
        chooser = awaitChooser(desktop);
        approve(chooser, other);
        clickDialog(desktop, "Confirm", "No");
        awaitIdle(desktop, unexpected);
        Check.equal(oldBytes, Files.readString(other), "overwrite refusal preserves exact file bytes");
        Check.isTrue(edt(() -> desktop.app().editor().isDirty()), "overwrite refusal preserves dirty");

        Path export = temporary.resolve("gui-results.csv");
        startMenu(desktop, "File", "Export Results CSV...");
        chooser = awaitChooser(desktop);
        approve(chooser, export);
        awaitIdle(desktop, unexpected);
        Check.isTrue(Files.readString(export).contains("average_waiting_time,3.3333\r\n"), "GUI chosen export bytes");
        System.out.println("PASS GUI FILE DIALOGS: pending name Save and .csv extension; dirty Open -> Save -> "
                + "successful write -> Open continuation; chooser Cancel; unsaved Cancel; overwrite No preserves "
                + "bytes and dirty state; results export via chosen destination. Partial flow coverage only.");
    }

    private static void checkFreshProcessForm(Desktop desktop, String nextId) {
        Check.equal(nextId, processField(desktop, "Process ID").getText(), "fresh form Process ID");
        Check.equal("0", processField(desktop, "Arrival time").getText(), "fresh form Arrival time");
        Check.equal("1", processField(desktop, "Burst time").getText(), "fresh form Burst time");
    }

    private static JTextField processField(Desktop desktop, String label) {
        return (JTextField) find(desktop.frame().section(0), component -> component instanceof JTextField field
                && label.equals(field.getAccessibleContext().getAccessibleName()));
    }

    private static void setPendingName(Desktop desktop, String value) throws Exception {
        edt(() -> {
            desktop.frame().showTab(0);
            JTextField field = (JTextField) find(desktop.frame().section(0),
                    c -> c instanceof JTextField text && "Scenario name".equals(
                            text.getAccessibleContext().getAccessibleName()));
            field.setText(value); // No action or focus event: the subsequent command must commit this text.
            return null;
        });
    }

    private static void startMenu(Desktop desktop, String menuName, String itemName) throws Exception {
        JMenuItem item = edt(() -> menu(desktop.frame().getJMenuBar(), menuName, itemName));
        SwingUtilities.invokeLater(item::doClick); // Modal dialogs must not block this test's main thread.
    }

    private static JFileChooser awaitChooser(Desktop desktop) throws Exception {
        return awaitComponent(() -> {
            for (Window window : Window.getWindows()) {
                if (window.isShowing() && ownedBy(window, desktop.frame())) {
                    for (Component component : descendants(window)) {
                        if (component instanceof JFileChooser chooser) {
                            return chooser;
                        }
                    }
                }
            }
            return null;
        }, "file chooser");
    }

    private static void approve(JFileChooser chooser, Path target) throws Exception {
        edt(() -> {
            chooser.setSelectedFile(target.toFile());
            chooser.approveSelection();
            return null;
        });
    }

    private static void clickDialog(Desktop desktop, String title, String buttonText) throws Exception {
        JDialog dialog = awaitComponent(() -> {
            for (Window window : Window.getWindows()) {
                if (window instanceof JDialog d && d.isShowing() && d.getTitle().equals(title)
                        && ownedBy(d, desktop.frame())) {
                    return d;
                }
            }
            return null;
        }, title + " dialog");
        JButton button = edt(() -> button(dialog, buttonText));
        SwingUtilities.invokeLater(button::doClick);
    }

    private static boolean ownedBy(Window window, Window owner) {
        for (Window parent = window.getOwner(); parent != null; parent = parent.getOwner()) {
            if (parent == owner) {
                return true;
            }
        }
        return false;
    }

    private static boolean sectionIsAtTop(Component content) {
        Container section = content.getParent();
        return section.getParent().getParent() instanceof JViewport viewport
                && viewport.getViewPosition().y == section.getY();
    }

    private static <T> T awaitComponent(Callable<T> probe, String description) throws Exception {
        long deadline = System.nanoTime() + 20_000_000_000L;
        while (System.nanoTime() < deadline) {
            T found = edt(probe);
            if (found != null) {
                return found;
            }
            Thread.sleep(25); // Main test thread only.
        }
        throw new AssertionError("Timed out waiting for " + description);
    }

    private static void awaitIdle(Desktop desktop, AtomicReference<Throwable> unexpected) throws Exception {
        long deadline = System.nanoTime() + 20_000_000_000L;
        while (edt(desktop.frame()::isBusy)) {
            if (unexpected.get() != null) {
                throw new AssertionError("Uncaught desktop error", unexpected.get());
            }
            if (System.nanoTime() > deadline) {
                throw new AssertionError("Desktop task did not finish within 20 seconds; inspect owned error dialogs.");
            }
            Thread.sleep(25); // Main test thread only; never the EDT.
        }
        edt(() -> null); // Drain the apply action before reading its state.
    }

    private static <T> T edt(Callable<T> action) throws Exception {
        FutureTask<T> task = new FutureTask<>(action);
        SwingUtilities.invokeAndWait(task);
        return task.get();
    }

    private static JButton button(Component root, String text) {
        JButton button = (JButton) find(root, c -> c instanceof JButton b && b.getText().equals(text));
        Check.isTrue(button.isEnabled(), "button enabled: " + text);
        return button;
    }

    private static void startSchedule(Component simulator) {
        JButton schedule = button(simulator, "Play Schedule");
        if (!schedule.isShowing()) { button(simulator, "More Playback").doClick(); }
        schedule.doClick();
    }

    private static JMenuItem menu(JMenuBar bar, String menuName, String itemName) {
        for (int i = 0; i < bar.getMenuCount(); i++) {
            JMenu menu = bar.getMenu(i);
            if (menu != null && menu.getText().equals(menuName)) {
                for (Component component : menu.getMenuComponents()) {
                    if (component instanceof JMenuItem item && item.getText().equals(itemName)) {
                        Check.isTrue(item.isEnabled(), "menu item enabled: " + itemName);
                        return item;
                    }
                }
            }
        }
        throw new AssertionError("Missing menu action " + menuName + " / " + itemName);
    }

    private static Component find(Component root, Predicate<Component> predicate) {
        for (Component component : descendants(root)) {
            if (predicate.test(component)) {
                return component;
            }
        }
        throw new AssertionError("Required desktop component was not found under " + root.getClass().getSimpleName());
    }

    private static List<Component> descendants(Component root) {
        List<Component> components = new ArrayList<>();
        components.add(root);
        if (root instanceof Container container) {
            for (Component child : container.getComponents()) {
                components.addAll(descendants(child));
            }
        }
        return components;
    }
}
