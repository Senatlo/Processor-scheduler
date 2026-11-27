package scheduler.ui;

import javax.swing.table.AbstractTableModel;
import scheduler.controller.ScenarioEditor;
import scheduler.model.ProcessSpec;

/** Read-only process table preserving input order. */
public final class ProcessTableModel extends AbstractTableModel {
    private static final String[] NAMES = {"#", "Process ID", "Arrival", "Burst"};
    private final ScenarioEditor editor;
    public ProcessTableModel(ScenarioEditor editor) {
        this.editor = editor; editor.addChangeListener(this::fireTableDataChanged);
    }
    @Override public int getRowCount() { return editor.processes().size(); }
    @Override public int getColumnCount() { return NAMES.length; }
    @Override public String getColumnName(int col) { return NAMES[col]; }
    @Override public Object getValueAt(int row, int col) {
        ProcessSpec p = editor.processes().get(row);
        return switch (col) { case 0 -> row + 1; case 1 -> p.id(); case 2 -> p.arrivalTime();
            default -> p.burstTime(); };
    }
}
