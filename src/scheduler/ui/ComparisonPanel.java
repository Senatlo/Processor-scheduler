package scheduler.ui;

import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.GridLayout;
import java.util.List;
import java.util.stream.Collectors;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSpinner;
import javax.swing.SpinnerNumberModel;
import javax.swing.table.DefaultTableModel;
import scheduler.controller.AppController;
import scheduler.engine.ComparisonService;
import scheduler.model.AlgorithmType;
import scheduler.model.ComparisonResult;
import scheduler.model.Formats;
import scheduler.model.ProcessMetrics;
import scheduler.model.SummaryMetrics;

/** Side-by-side comparisons on one immutable scenario snapshot. */
public final class ComparisonPanel extends JPanel {
    private final AppController app;
    private final SchedulerFrame frame;
    private final JButton compare = WorkspaceTheme.primaryButton("Compare All Algorithms"), save = new JButton("Save to History");
    private final JButton export = new JButton("Export CSV...");
    private final JSpinner quantum;
    private final JLabel description = new JLabel(), winners = new JLabel(), stale = new JLabel();
    private final DefaultTableModel summary = readOnly("Algorithm", "Avg wait", "Avg turnaround", "Avg response",
            "CPU util.", "Throughput", "Makespan", "Dispatches");
    private final DefaultTableModel waiting = readOnly("ID", "FCFS", "SJF", "RR");
    private final BarChartPanel bars = new BarChartPanel();
    private final GanttChartPanel[] charts = {new GanttChartPanel(), new GanttChartPanel(), new GanttChartPanel()};
    private ComparisonResult displayed;
    public ComparisonPanel(AppController app, SchedulerFrame frame) {
        super(new BorderLayout(8, 8)); this.app = app; this.frame = frame;
        setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
        quantum = new JSpinner(new SpinnerNumberModel(app.editor().quantum(), 1, 1000, 1));
        quantum.setLocale(java.util.Locale.ROOT); quantum.setEditor(new JSpinner.NumberEditor(quantum, "0"));
        JPanel controls = new JPanel(new FlowLayout(FlowLayout.LEADING, 6, 2));
        controls.add(new JLabel("Round Robin quantum")); controls.add(quantum);
        controls.add(compare); controls.add(save); controls.add(export);
        JPanel top = new JPanel(new BorderLayout(0, 5));
        top.add(controls, BorderLayout.NORTH); top.add(description); top.add(stale, BorderLayout.SOUTH);
        add(top, BorderLayout.NORTH);
        JPanel metrics = new JPanel(new BorderLayout(0, 6));
        metrics.setBorder(WorkspaceTheme.sectionBorder("Summary metrics"));
        JScrollPane summaryTable = new JScrollPane(WorkspaceTheme.table(summary));
        summaryTable.setPreferredSize(new Dimension(700, 105));
        metrics.add(summaryTable);
        metrics.add(winners, BorderLayout.SOUTH);
        JPanel chartStack = new JPanel(new GridLayout(3, 1, 0, 6));
        chartStack.setBorder(WorkspaceTheme.sectionBorder("Execution timelines"));
        for (int i = 0; i < charts.length; i++) {
            JPanel timeline = new JPanel(new BorderLayout(6, 0));
            timeline.add(new JLabel(AlgorithmType.values()[i].code()), BorderLayout.WEST);
            timeline.add(new JScrollPane(charts[i]));
            chartStack.add(timeline);
        }
        JPanel chartsRow = new JPanel(new GridLayout(1, 2, 10, 0));
        JPanel averageWaiting = new JPanel(new BorderLayout());
        averageWaiting.setBorder(WorkspaceTheme.sectionBorder("Average waiting time"));
        averageWaiting.add(bars);
        chartsRow.add(averageWaiting);
        chartsRow.add(chartStack);
        chartsRow.setPreferredSize(new Dimension(800, 360));
        JScrollPane waitingTable = new JScrollPane(WorkspaceTheme.table(waiting));
        waitingTable.setBorder(WorkspaceTheme.sectionBorder("Waiting time by process"));
        waitingTable.setPreferredSize(new Dimension(700, 120));
        JPanel detail = new JPanel(new BorderLayout(0, 10));
        detail.add(metrics, BorderLayout.NORTH);
        detail.add(chartsRow);
        detail.add(waitingTable, BorderLayout.SOUTH);
        JScrollPane scroll = new JScrollPane(detail);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.getVerticalScrollBar().setUnitIncrement(20);
        add(scroll);
        compare.addActionListener(e -> compareAll()); save.addActionListener(e -> frame.saveComparisonHistory());
        export.addActionListener(e -> frame.exportComparison()); quantum.addChangeListener(e -> app.editor().setQuantum((Integer) quantum.getValue()));
        app.addChangeListener(this::refresh); refresh();
    }
    public void compareAll() {
        if (!compare.isEnabled() || !frame.flushEditor()) { return; } var scenario = app.editor().snapshot();
        frame.task(() -> app.compare(scenario), result -> {
            app.acceptComparison(result); frame.showTab(2); frame.status("Comparison complete: identical inputs for all algorithms.");
        }, "Invalid Input", false, false);
    }
    public boolean flushQuantum() {
        var parsed = scheduler.engine.ScenarioValidator.parseQuantum(((JSpinner.DefaultEditor) quantum.getEditor()).getTextField().getText());
        if (!parsed.ok()) { Dialogs.errors(this, "Invalid Input", parsed.errors()); return false; }
        quantum.setValue(parsed.value()); return true;
    }
    public void refresh() {
        quantum.setValue(app.editor().quantum()); compare.setEnabled(!frame.isBusy() && !app.editor().processes().isEmpty());
        save.setEnabled(!app.isHistoryBusy() && app.historySavingEnabled() && app.comparison().isPresent()); export.setEnabled(app.comparison().isPresent());
        boolean needsComparison = app.isComparisonStale();
        stale.setVisible(needsComparison);
        stale.setText(needsComparison ? "Settings changed. Compare again to update the results." : "");
        ComparisonResult c = app.comparison().orElse(null);
        if (c == null) { description.setText("Press Compare All Algorithms to run FCFS, SJF and Round Robin on the current processes."); return; }
        description.setText("Compared: " + c.scenario().name() + " (" + c.scenario().processes().size() + " processes), identical inputs for all algorithms");
        if (displayed == c) { return; } displayed = c; summary.setRowCount(0); waiting.setRowCount(0);
        for (AlgorithmType t : AlgorithmType.values()) {
            var r = c.results().get(t); SummaryMetrics s = r.summary();
            summary.addRow(new Object[]{t.tableLabel(c.scenario().quantum()), Formats.decimal2(s.averageWaiting()),
                Formats.decimal2(s.averageTurnaround()), Formats.decimal2(s.averageResponse()), Formats.percent2(s.cpuUtilizationPercent()),
                Formats.decimal3(s.throughput()), s.makespan(), s.dispatchCount()});
            charts[t.ordinal()].setResult(r, false);
        }
        int commonWidth = java.util.Arrays.stream(charts)
                .mapToInt(chart -> chart.getParent() == null || chart.getParent().getWidth() == 0
                        ? 420 : chart.getParent().getWidth()).min().orElse(420);
        for (GanttChartPanel chart : charts) { chart.fitToWidth(commonWidth); }
        List<ProcessMetrics> rows = c.results().get(AlgorithmType.FCFS).processMetrics();
        for (int i = 0; i < rows.size(); i++) {
            waiting.addRow(new Object[]{rows.get(i).processId(), rows.get(i).waitingTime(),
                c.results().get(AlgorithmType.SJF).processMetrics().get(i).waitingTime(),
                c.results().get(AlgorithmType.RR).processMetrics().get(i).waitingTime()});
        }
        List<AlgorithmType> lowW = ComparisonService.lowestAverageWaiting(c), lowT = ComparisonService.lowestAverageTurnaround(c);
        winners.setText("Lowest average waiting time: " + codes(lowW) + " (" + Formats.decimal2(c.results().get(lowW.get(0)).summary().averageWaiting())
                + "). Lowest average turnaround: " + codes(lowT) + " (" + Formats.decimal2(c.results().get(lowT.get(0)).summary().averageTurnaround()) + ").");
        bars.setResult(c);
    }
    private static String codes(List<AlgorithmType> types) { return types.stream().map(AlgorithmType::code).collect(Collectors.joining(", ")); }
    private static DefaultTableModel readOnly(String... names) {
        return new DefaultTableModel(names, 0) { @Override public boolean isCellEditable(int r, int c) { return false; } };
    }
}
