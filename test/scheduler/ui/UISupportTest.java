package scheduler.ui;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.util.List;
import javax.swing.SwingUtilities;
import scheduler.engine.Fixtures;
import scheduler.engine.SchedulerEngine;
import scheduler.engine.SnapshotCalculator;
import scheduler.model.AlgorithmType;
import scheduler.model.SimulationResult;
import scheduler.testing.Check;
import scheduler.testing.TestSuite;

/** Real Swing models and rendering, exercised on the EDT with literal QA-02 F-01 values. */
public final class UISupportTest implements TestSuite {
    @Override public String name() { return "UISupportTest"; }
    @Override public List<Test> tests() {
        return List.of(new Test("TC-UI-01 all palette labels meet contrast and known choices", UISupportTest::palette),
                new Test("UNIT UI result state and event tables use the playback snapshot", () ->
                        SwingUtilities.invokeAndWait(UISupportTest::tables)),
                new Test("UNIT UI Gantt paints and resolves exact slice boundaries", () ->
                        SwingUtilities.invokeAndWait(UISupportTest::gantt)));
    }
    private static void palette() {
        for (int i = 0; i < 7; i++) {
            Color fill = Palette.processColor(i);
            Color text = Palette.labelColorFor(fill);
            Check.equal(i == 0 ? Color.WHITE : Color.BLACK, text, "known label " + i);
            Check.isTrue(Palette.contrast(fill, text) >= 4.5, "contrast " + i);
        }
        Check.equal(Color.BLACK, Palette.labelColorFor(Palette.IDLE), "idle black");
        Check.isTrue(Palette.contrast(Palette.IDLE, Color.BLACK) >= 4.5, "idle contrast");
        Check.isTrue(Palette.contrast(Palette.UPCOMING, Palette.UPCOMING_TEXT) >= 4.5, "upcoming contrast");
        Check.equal(21.0, Palette.contrast(Color.WHITE, Color.BLACK), "known white/black contrast");
    }
    private static SimulationResult result() { return new SchedulerEngine().simulate(Fixtures.f01(2), AlgorithmType.RR); }
    private static void tables() {
        SimulationResult result = result();
        MetricsTableModel metrics = new MetricsTableModel(); metrics.setResult(result);
        Check.equal(3, metrics.getRowCount(), "three processes");
        Check.equal(4, metrics.getValueAt(0, 6), "P1 wait");
        Check.equal(1, metrics.getValueAt(1, 7), "P2 response");
        Check.isFalse(metrics.isCellEditable(0, 0), "read only");
        SlicesTableModel slices = new SlicesTableModel(); slices.setResult(result);
        Check.equal(6, slices.getRowCount(), "six RR slices");
        EventLogTableModel events = new EventLogTableModel(); events.setResult(result);
        events.setVisibleCount(7);
        Check.equal(7, events.getRowCount(), "events at t2");
        Check.equal(2, events.getValueAt(6, 0), "event time at t2");
        events.setVisibleCount(19);
        Check.equal(19, events.getRowCount(), "all events");
        events.setVisibleCount(2);
        Check.equal(2, events.getRowCount(), "reset shrinks visible rows");
        ProcessStateTableModel states = new ProcessStateTableModel();
        states.setSnapshot(result, SnapshotCalculator.at(result, 2));
        Check.equal(3, states.getRowCount(), "three state rows");
    }
    private static void gantt() {
        GanttChartPanel chart = new GanttChartPanel();
        chart.setResult(result(), true);
        chart.setSize(700, 110);
        chart.setTime(2);
        BufferedImage image = new BufferedImage(700, 110, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = image.createGraphics();
        try { chart.paint(graphics); } finally { graphics.dispose(); }
        Check.isTrue(chart.getAccessibleContext().getAccessibleDescription().startsWith("P1 0 to 2, P2 2 to 4"),
                "accessible slices");
        MouseEvent atBoundary = new MouseEvent(chart, MouseEvent.MOUSE_MOVED, 0, 0, 56, 40, 0, false);
        Check.equal("P2: [2, 4) - 2 time units", chart.getToolTipText(atBoundary), "half-open boundary tooltip");
        chart.setUpcoming(false); chart.setTime(1);
        graphics = image.createGraphics();
        try { chart.paint(graphics); } finally { graphics.dispose(); }
        Check.equal(Color.WHITE.getRGB(), image.getRGB(50, 60), "upcoming portion omitted");
        chart.fitToWidth(300);
        Check.equal(292, chart.getPreferredSize().width, "documented common-width fit geometry");
    }
}
