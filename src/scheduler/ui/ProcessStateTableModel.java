package scheduler.ui;

import java.util.List;
import javax.swing.table.AbstractTableModel;
import scheduler.model.ProcessSpec;
import scheduler.model.ProcessStatus;
import scheduler.model.SimulationResult;
import scheduler.model.TimelineSnapshot;

/** Snapshot process states in the scenario's input order. */
public final class ProcessStateTableModel extends AbstractTableModel {
    private static final String[] NAMES = {"ID", "State", "Remaining", "Arrival", "Burst"};
    private List<ProcessStatus> rows = List.of();
    private List<ProcessSpec> specs = List.of();
    public void setSnapshot(SimulationResult r, TimelineSnapshot s) {
        rows = s.processes(); specs = r.scenario().processes(); fireTableDataChanged();
    }
    @Override public int getRowCount() { return rows.size(); }
    @Override public int getColumnCount() { return NAMES.length; }
    @Override public String getColumnName(int c) { return NAMES[c]; }
    @Override public Object getValueAt(int r, int c) {
        ProcessStatus p = rows.get(r);
        return switch (c) { case 0 -> p.processId(); case 1 -> p.state().label(); case 2 -> p.remaining();
            case 3 -> specs.get(r).arrivalTime(); default -> specs.get(r).burstTime(); };
    }
}
