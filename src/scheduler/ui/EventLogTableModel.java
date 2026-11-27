package scheduler.ui;

import java.util.List;
import javax.swing.table.AbstractTableModel;
import scheduler.model.SimulationEvent;
import scheduler.model.SimulationResult;

/** Incrementally exposes events up to the current playback time. */
public final class EventLogTableModel extends AbstractTableModel {
    private List<SimulationEvent> events = List.of();
    private int visible;
    public void setResult(SimulationResult r) { events = r.events(); visible = 0; fireTableDataChanged(); }
    public void setVisibleCount(int count) {
        int previous = visible; visible = count;
        if (count > previous) { fireTableRowsInserted(previous, count - 1); }
        else if (count < previous) { fireTableRowsDeleted(count, previous - 1); }
    }
    @Override public int getRowCount() { return visible; }
    @Override public int getColumnCount() { return 3; }
    @Override public String getColumnName(int c) { return new String[]{"Time", "Event", "Description"}[c]; }
    @Override public Object getValueAt(int r, int c) {
        SimulationEvent e = events.get(r);
        return switch (c) { case 0 -> e.time(); case 1 -> e.type(); default -> e.message(); };
    }
}
