package scheduler.ui;

import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.awt.GridLayout;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import scheduler.controller.AppController;
import scheduler.storage.DataDirectory;
import scheduler.storage.HistoryEntry;

/** Export controls and durable run history (DES-04 section 4.4). */
public final class ReportsPanel extends JPanel {
    private final AppController app;
    private final SchedulerFrame frame;
    private final JLabel simulation = new JLabel(), comparison = new JLabel(), warning = new JLabel(), empty = new JLabel();
    private final JButton results = new JButton("Export Results CSV..."), events = new JButton("Export Event Log...");
    private final JButton comparisons = new JButton("Export Comparison CSV..."), refresh = new JButton("Refresh");
    private final JButton open = WorkspaceTheme.primaryButton("Open Selected"), delete = new JButton("Delete Selected...");
    private final HistoryTableModel model = new HistoryTableModel();
    private final JTable table = WorkspaceTheme.table(model);
    public ReportsPanel(AppController app, SchedulerFrame frame, DataDirectory data) {
        super(new BorderLayout(8, 8)); this.app = app; this.frame = frame;
        setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
        JPanel top = new JPanel(new GridLayout(0, 1, 5, 5));
        top.setBorder(WorkspaceTheme.sectionBorder("Export current results"));
        JPanel single = new JPanel(new BorderLayout(6, 0));
        JPanel singleActions = new JPanel(new FlowLayout(FlowLayout.TRAILING, 6, 2));
        singleActions.add(results); singleActions.add(events);
        single.add(simulation); single.add(singleActions, BorderLayout.EAST);
        JPanel all = new JPanel(new BorderLayout(6, 0));
        all.add(comparison); all.add(comparisons, BorderLayout.EAST);
        top.add(single); top.add(all); add(top, BorderLayout.NORTH);
        JPanel history = new JPanel(new BorderLayout(4, 4)); JPanel heading = new JPanel(new BorderLayout());
        history.setBorder(WorkspaceTheme.sectionBorder("Saved runs"));
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.TRAILING, 6, 2));
        actions.add(open); actions.add(delete); actions.add(refresh);
        heading.add(new JLabel("Newest first")); heading.add(actions, BorderLayout.EAST); history.add(heading, BorderLayout.NORTH);
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        history.add(new JScrollPane(table)); history.add(empty, BorderLayout.SOUTH); add(history);
        JPanel bottom = new JPanel(new BorderLayout(0, 4));
        JTextField path = new JTextField("Data folder: " + data.history().toAbsolutePath().getParent()
                + " (history: " + data.history().resolve("history-index.csv") + ")");
        path.setEditable(false);
        path.setToolTipText(path.getText());
        bottom.add(path);
        bottom.add(warning, BorderLayout.SOUTH);
        add(bottom, BorderLayout.SOUTH);
        results.addActionListener(e -> frame.exportResults()); events.addActionListener(e -> frame.exportEvents());
        comparisons.addActionListener(e -> frame.exportComparison()); refresh.addActionListener(e -> frame.refreshHistory());
        open.addActionListener(e -> openSelected()); delete.addActionListener(e -> deleteSelected());
        ProcessManagerPanel.bind(table, "ENTER", "open", this::openSelected);
        ProcessManagerPanel.bind(table, "TAB", "leave", table::transferFocus);
        ProcessManagerPanel.bind(table, "shift TAB", "back", table::transferFocusBackward);
        table.addMouseListener(new MouseAdapter() { @Override public void mouseClicked(MouseEvent e) {
            if (e.getClickCount() == 2) { openSelected(); }
        } });
        table.getSelectionModel().addListSelectionListener(e -> updateButtons());
        app.addChangeListener(this::refresh); refresh();
    }
    private HistoryEntry selected() { return table.getSelectedRow() < 0 ? null : model.entry(table.getSelectedRow()); }
    private void openSelected() { HistoryEntry e = selected(); if (e != null && open.isEnabled()) { frame.openHistory(e); } }
    private void deleteSelected() { HistoryEntry e = selected(); if (e != null && delete.isEnabled()) { frame.deleteHistory(e); } }
    private void updateButtons() {
        boolean available = !app.isHistoryBusy() && selected() != null;
        open.setEnabled(available); delete.setEnabled(available && app.historySavingEnabled()); refresh.setEnabled(!app.isHistoryBusy());
    }
    public void refresh() {
        simulation.setText(app.simulation().map(r -> "Simulation: " + r.algorithm().showingLabel(r.quantum()) + " - " + r.scenario().name())
                .orElse("No simulation result yet."));
        comparison.setText(app.comparison().map(c -> "Comparison: " + c.scenario().name() + " (q=" + c.scenario().quantum() + ")")
                .orElse("No comparison result yet."));
        results.setEnabled(app.simulation().isPresent()); events.setEnabled(app.simulation().isPresent()); comparisons.setEnabled(app.comparison().isPresent());
        String selectedId = selected() == null ? null : selected().entryId(); model.setEntries(app.history());
        if (selectedId != null) { for (int i = 0; i < model.getRowCount(); i++) {
            if (model.entry(i).entryId().equals(selectedId)) { table.setRowSelectionInterval(i, i); break; }
        } }
        empty.setText(model.getRowCount() == 0 ? "No saved runs yet. Use Save to History after running a simulation or comparison." : " ");
        empty.setVisible(model.getRowCount() == 0);
        warning.setVisible(!app.warnings().isEmpty());
        warning.setText(app.warnings().isEmpty() ? "" : "Warning: " + String.join(" ", app.warnings())); updateButtons();
    }
}
