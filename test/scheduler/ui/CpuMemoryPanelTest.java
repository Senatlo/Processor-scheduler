package scheduler.ui;

import java.awt.Component;
import java.awt.Container;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.util.List;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.SwingUtilities;
import scheduler.controller.PlaybackController;
import scheduler.controller.PlaybackState;
import scheduler.engine.Fixtures;
import scheduler.engine.SchedulerEngine;
import scheduler.engine.SnapshotCalculator;
import scheduler.model.AlgorithmType;
import scheduler.model.CpuLessonSnapshot.Stage;
import scheduler.model.SimulationResult;
import scheduler.testing.Check;
import scheduler.testing.TestSuite;

/** Actual Swing controls and CPU-stage rendering, confined to the EDT. */
public final class CpuMemoryPanelTest implements TestSuite {
    @Override public String name() { return "CpuMemoryPanelTest"; }
    @Override public List<Test> tests() {
        return List.of(new Test("TC-CPU-04 micro-step controls do not consume scheduler time", () ->
                SwingUtilities.invokeAndWait(CpuMemoryPanelTest::controls)),
                new Test("UNIT CPU lesson selection and scheduler changes reset micro-cycle", () ->
                        SwingUtilities.invokeAndWait(CpuMemoryPanelTest::selection)),
                new Test("UNIT CPU diagram paints LOAD ADD STORE and idle stages at narrow and wide sizes", () ->
                        SwingUtilities.invokeAndWait(CpuMemoryPanelTest::paint)));
    }
    private static SimulationResult result() { return new SchedulerEngine().simulate(Fixtures.f01(2), AlgorithmType.RR); }
    private static void controls() {
        PlaybackController playback = new PlaybackController();
        SimulationResult result = result(); playback.load(result);
        CpuMemoryPanel panel = new CpuMemoryPanel(playback);
        panel.setSnapshot(result, playback.snapshot(), playback.state());
        for (int i = 1; i <= 5; i++) {
            panel.nextMicroStep();
            Check.equal(Stage.values()[i], panel.lessonSnapshot().stage(), "micro-stage");
            Check.equal(0, playback.time(), "scheduler time fixed");
        }
        Check.equal(10, panel.lessonSnapshot().registers().r0(), "LOAD result at WB");
        JLabel acc = valueLabel(panel, "Accumulator value");
        JLabel ram = valueLabel(panel, "RAM X value");
        Check.equal("0 → 10 preview", acc.getText(), "LOAD shows the committed and preview accumulator values");
        Check.equal("10", ram.getText(), "LOAD leaves RAM unchanged");
        Check.same(result, playback.result().orElseThrow(), "original result identity");
        panel.resetCycle();
        Check.equal(Stage.BEFORE, panel.lessonSnapshot().stage(), "reset cycle");
        findButton(panel, "Play cycle").doClick();
        Check.isTrue(panel.isCycleRunning(), "autoplay timer started");
        findButton(panel, "Pause cycle").doClick();
        Check.isFalse(panel.isCycleRunning(), "pause timer stopped");
        panel.setSnapshot(result, SnapshotCalculator.at(result, 5), PlaybackState.PAUSED);
        for (int i = 0; i < 4; i++) { panel.nextMicroStep(); }
        Check.equal("11", acc.getText(), "STORE leaves the accumulator unchanged");
        Check.equal("10 → 11 preview", ram.getText(), "STORE shows the uncommitted memory change");
        panel.setSnapshot(result, SnapshotCalculator.at(result, 6), PlaybackState.PAUSED);
        ((JComboBox<?>) find(panel, JComboBox.class)).setSelectedItem("P1");
        Check.equal("11", ram.getText(), "the committed memory value has no preview label");
        panel.clear();
        Check.equal("—", acc.getText(), "no process clears the accumulator value");
        Check.equal("—", ram.getText(), "no process clears the memory value");
        panel.stopCycle();
    }
    private static void selection() {
        PlaybackController playback = new PlaybackController();
        SimulationResult result = result(); playback.load(result);
        CpuMemoryPanel panel = new CpuMemoryPanel(playback);
        panel.setSnapshot(result, SnapshotCalculator.at(result, 2), PlaybackState.PAUSED);
        panel.nextMicroStep();
        JComboBox<?> selector = (JComboBox<?>) find(panel, JComboBox.class);
        selector.setSelectedItem("P1");
        Check.equal(Stage.BEFORE, panel.lessonSnapshot().stage(), "selection resets cycle");
        Check.isFalse(panel.lessonSnapshot().canExecute(), "cannot execute inactive context");
        Check.isFalse(findButton(panel, "Step Instruction Stage").isEnabled(), "inactive step button disabled");
        selector.setSelectedItem("Follow CPU");
        Check.equal("P2", panel.lessonSnapshot().selected().processId(), "follows CPU");
        panel.nextMicroStep();
        panel.setSnapshot(result, SnapshotCalculator.at(result, 3), PlaybackState.PAUSED);
        Check.equal(Stage.BEFORE, panel.lessonSnapshot().stage(), "time resets cycle");
        panel.clear(); Check.equal(null, panel.lessonSnapshot(), "clear removes old lesson");
    }
    private static void paint() {
        SimulationResult result = result();
        CpuMemoryPanel panel = new CpuMemoryPanel(new PlaybackController());
        for (int time : new int[]{0, 1, 5, 10}) {
            for (int width : new int[]{800, 1100}) {
                panel.setSnapshot(result, SnapshotCalculator.at(result, time), PlaybackState.PAUSED);
                for (int stage = 0; stage < 6; stage++) {
                    panel.setSize(width, 400); layout(panel);
                    BufferedImage image = new BufferedImage(width, 400, BufferedImage.TYPE_INT_RGB);
                    Graphics2D g = image.createGraphics();
                    try { panel.paint(g); } finally { g.dispose(); }
                    panel.nextMicroStep();
                }
            }
        }
        SimulationResult idle = new SchedulerEngine().simulate(Fixtures.f02(), AlgorithmType.RR);
        panel.setSnapshot(idle, SnapshotCalculator.at(idle, 0), PlaybackState.READY);
        panel.setSize(1100, 400); layout(panel);
        BufferedImage idleImage = new BufferedImage(1100, 400, BufferedImage.TYPE_INT_RGB);
        Graphics2D idleGraphics = idleImage.createGraphics();
        try { panel.paint(idleGraphics); } finally { idleGraphics.dispose(); }
        panel.stopCycle();
    }
    private static JButton findButton(Container root, String text) {
        for (Component component : root.getComponents()) {
            if (component instanceof JButton button && button.getText().equals(text)) { return button; }
            if (component instanceof Container child) {
                JButton found = findButton(child, text); if (found != null) { return found; }
            }
        }
        return null;
    }
    private static Component find(Container root, Class<?> type) {
        for (Component component : root.getComponents()) {
            if (type.isInstance(component)) { return component; }
            if (component instanceof Container child) {
                Component found = find(child, type); if (found != null) { return found; }
            }
        }
        return null;
    }
    private static JLabel valueLabel(Container root, String name) {
        for (Component component : root.getComponents()) {
            if (component instanceof JLabel label && name.equals(label.getAccessibleContext().getAccessibleName())) {
                return label;
            }
            if (component instanceof Container child) {
                JLabel found = valueLabel(child, name);
                if (found != null) { return found; }
            }
        }
        return null;
    }
    private static void layout(Container parent) {
        parent.doLayout();
        for (Component component : parent.getComponents()) {
            if (component instanceof Container child) { layout(child); }
        }
    }
}
