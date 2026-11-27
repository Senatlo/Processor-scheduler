package scheduler.ui;

import java.util.List;
import java.util.stream.Collectors;
import javax.swing.table.AbstractTableModel;
import scheduler.model.Formats;
import scheduler.storage.HistoryEntry;

/** Newest-first history presentation; stored values remain distinct from recalculated results. */
public final class HistoryTableModel extends AbstractTableModel {
    private static final String[] NAMES = {"Saved at", "Kind", "Scenario", "Algorithm(s)", "Avg wait", "Avg TAT", "Makespan", "Status"};
    private List<HistoryEntry> entries = List.of();
    public void setEntries(List<HistoryEntry> value) { entries = List.copyOf(value); fireTableDataChanged(); }
    public HistoryEntry entry(int row) { return entries.get(row); }
    @Override public int getRowCount() { return entries.size(); }
    @Override public int getColumnCount() { return NAMES.length; }
    @Override public String getColumnName(int c) { return NAMES[c]; }
    @Override public Object getValueAt(int row, int col) {
        HistoryEntry e = entries.get(row);
        return switch (col) {
            case 0 -> Formats.timestamp(e.savedAt()); case 1 -> e.kind(); case 2 -> e.scenarioName();
            case 3 -> e.rows().stream().map(r -> r.algorithm().tableLabel(e.quantum())).collect(Collectors.joining(", "));
            case 4 -> range(e.rows().stream().mapToDouble(r -> Double.parseDouble(r.averageWaiting())).min().orElse(0),
                    e.rows().stream().mapToDouble(r -> Double.parseDouble(r.averageWaiting())).max().orElse(0));
            case 5 -> range(e.rows().stream().mapToDouble(r -> Double.parseDouble(r.averageTurnaround())).min().orElse(0),
                    e.rows().stream().mapToDouble(r -> Double.parseDouble(r.averageTurnaround())).max().orElse(0));
            case 6 -> e.rows().get(0).makespan(); default -> e.scenarioFileExists() ? "OK" : "Scenario file missing";
        };
    }
    private static String range(double min, double max) {
        return Formats.decimal2(min) + (min == max ? "" : "-" + Formats.decimal2(max));
    }
}
