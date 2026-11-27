package scheduler.ui;

import java.util.List;
import javax.swing.table.AbstractTableModel;
import scheduler.model.ExecutionSlice;
import scheduler.model.SimulationResult;

/** Text alternative to the Gantt chart. */
public final class SlicesTableModel extends AbstractTableModel {
    private static final String[] NAMES = {"Kind", "Process", "Start", "End", "Length"};
    private List<ExecutionSlice> rows = List.of();
    public void setResult(SimulationResult r) { rows = r.slices(); fireTableDataChanged(); }
    @Override public int getRowCount() { return rows.size(); }
    @Override public int getColumnCount() { return NAMES.length; }
    @Override public String getColumnName(int c) { return NAMES[c]; }
    @Override public Object getValueAt(int r, int c) {
        ExecutionSlice s = rows.get(r);
        return switch (c) { case 0 -> s.kind(); case 1 -> s.processId() == null ? "Idle" : s.processId();
            case 2 -> s.start(); case 3 -> s.end(); default -> s.length(); };
    }
}
