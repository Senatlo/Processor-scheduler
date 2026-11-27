package scheduler.ui;

import java.util.List;
import javax.swing.table.AbstractTableModel;
import scheduler.model.ProcessMetrics;
import scheduler.model.SimulationResult;

/** Full per-process result, independent of playback position. */
public final class MetricsTableModel extends AbstractTableModel {
    private static final String[] NAMES = {"ID", "Arrival", "Burst", "First Start", "Completion",
        "Turnaround", "Waiting", "Response"};
    private List<ProcessMetrics> rows = List.of();
    public void setResult(SimulationResult r) { rows = r.processMetrics(); fireTableDataChanged(); }
    @Override public int getRowCount() { return rows.size(); }
    @Override public int getColumnCount() { return NAMES.length; }
    @Override public String getColumnName(int c) { return NAMES[c]; }
    @Override public Object getValueAt(int r, int c) {
        ProcessMetrics p = rows.get(r);
        return switch (c) { case 0 -> p.processId(); case 1 -> p.arrivalTime(); case 2 -> p.burstTime();
            case 3 -> p.firstStartTime(); case 4 -> p.completionTime(); case 5 -> p.turnaroundTime();
            case 6 -> p.waitingTime(); default -> p.responseTime(); };
    }
}
