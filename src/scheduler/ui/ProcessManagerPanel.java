package scheduler.ui;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.GridLayout;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.event.ActionEvent;
import java.util.List;
import java.util.stream.Collectors;
import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.KeyStroke;
import javax.swing.ListSelectionModel;
import javax.swing.border.Border;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import scheduler.controller.ScenarioEditor;
import scheduler.engine.CpuLessonEngine;
import scheduler.engine.CpuLessonEngine.ProgramPreview;
import scheduler.engine.ScenarioValidator;
import scheduler.model.ArithmeticLesson;
import scheduler.model.CpuLessonSnapshot.Operation;
import scheduler.model.Limits;
import scheduler.model.ProcessSpec;
import scheduler.model.ValidationError;
import scheduler.model.ValidationResult;

/** Process entry form and ordered list (DES-04 section 4.1). */
public final class ProcessManagerPanel extends JPanel {
    private final ScenarioEditor editor;
    private final JTextField name = new JTextField(30);
    private final JTextField id = new JTextField(16);
    private final JTextField arrival = new JTextField("0", 8);
    private final JTextField burst = new JTextField("1", 8);
    private final JLabel error = new JLabel(" ");
    private final JLabel summary = new JLabel();
    private final JLabel quantum = new JLabel();
    private final JLabel instructionPreview = new JLabel();
    private final JTable table;
    private final JButton add = WorkspaceTheme.primaryButton("Add"), update = new JButton("Update");
    private final JButton up = new JButton("Move Up"), down = new JButton("Move Down");
    private final JButton delete = new JButton("Delete");
    private final Border normalBorder = id.getBorder();
    public ProcessManagerPanel(ScenarioEditor editor, Runnable reset) {
        super(new BorderLayout(12, 12)); this.editor = editor;
        setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
        JPanel heading = new JPanel(); heading.add(new JLabel("Scenario name:")); heading.add(name); heading.add(quantum);
        add(heading, BorderLayout.NORTH);
        JPanel form = new JPanel(new BorderLayout(10, 4));
        form.setBorder(WorkspaceTheme.sectionBorder("Add or edit a process"));
        JPanel inputs = new JPanel(new GridLayout(0, 2, 8, 6));
        addInput(inputs, "Process ID", id);
        addInput(inputs, "Arrival time", arrival);
        addInput(inputs, "Burst time", burst);
        JPanel inputColumn = new JPanel(new BorderLayout());
        inputColumn.add(inputs, BorderLayout.NORTH);
        form.add(inputColumn, BorderLayout.WEST);
        JPanel preview = new JPanel(new BorderLayout());
        preview.setBorder(WorkspaceTheme.sectionBorder("Instruction preview"));
        preview.setBackground(Palette.ACCENT_TINT);
        instructionPreview.setBorder(BorderFactory.createEmptyBorder(4, 6, 4, 6));
        instructionPreview.setForeground(Palette.FLOW_TEXT);
        instructionPreview.setVerticalAlignment(JLabel.TOP);
        instructionPreview.setPreferredSize(new Dimension(232, 100));
        instructionPreview.setToolTipText("X is the memory value. ACC is the accumulator.");
        instructionPreview.getAccessibleContext().setAccessibleName("Instruction preview");
        preview.add(instructionPreview);
        form.add(preview, BorderLayout.CENTER);
        JPanel buttons = new JPanel(); buttons.add(add); buttons.add(update); JButton clear = new JButton("Clear Form");
        buttons.add(clear);
        JPanel formActions = new JPanel(new BorderLayout());
        error.setForeground(new Color(0xB00020));
        formActions.add(error, BorderLayout.NORTH);
        formActions.add(buttons);
        form.add(formActions, BorderLayout.SOUTH);
        table = WorkspaceTheme.table(new ProcessTableModel(editor));
        table.setSelectionMode(ListSelectionModel.MULTIPLE_INTERVAL_SELECTION); table.setAutoCreateRowSorter(false);
        table.getAccessibleContext().setAccessibleName("Processes in input order");
        JPanel list = new JPanel(new BorderLayout(4, 4)); list.setBorder(WorkspaceTheme.sectionBorder("Processes (input order)"));
        list.add(new JScrollPane(table)); JPanel commands = new JPanel(); commands.add(up); commands.add(down);
        commands.add(delete); JButton resetButton = new JButton("Reset List..."); commands.add(resetButton);
        list.add(commands, BorderLayout.SOUTH);
        JPanel body = new JPanel(new BorderLayout(12, 12)); body.add(form, BorderLayout.WEST); body.add(list);
        add(body); add(summary, BorderLayout.SOUTH);
        name.addActionListener(e -> flushName()); name.addFocusListener(new FocusAdapter() {
            @Override public void focusLost(FocusEvent e) { flushName(); }
        });
        add.addActionListener(e -> commit(false)); update.addActionListener(e -> commit(true));
        clear.addActionListener(e -> clearForm()); resetButton.addActionListener(e -> reset.run());
        delete.addActionListener(e -> {
            editor.delete(table.getSelectedRows());
            resetForm();
        });
        up.addActionListener(e -> move(true)); down.addActionListener(e -> move(false));
        for (JTextField field : List.of(id, arrival, burst)) {
            field.addActionListener(e -> commit(table.getSelectedRowCount() == 1));
            bind(field, "ESCAPE", "clear", this::clearForm);
        }
        bind(table, "DELETE", "delete", () -> delete.doClick());
        bind(table, "alt UP", "up", () -> up.doClick()); bind(table, "alt DOWN", "down", () -> down.doClick());
        bind(table, "ENTER", "edit", () -> { if (table.getSelectedRowCount() == 1) { id.requestFocusInWindow(); } });
        bind(table, "TAB", "leave", table::transferFocus); bind(table, "shift TAB", "back", table::transferFocusBackward);
        table.getSelectionModel().addListSelectionListener(e -> selectionChanged());
        burst.getDocument().addDocumentListener(new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent event) { refreshInstructionPreview(); }
            @Override public void removeUpdate(DocumentEvent event) { refreshInstructionPreview(); }
            @Override public void changedUpdate(DocumentEvent event) { refreshInstructionPreview(); }
        });
        editor.addChangeListener(this::refresh); resetForm(); refresh();
        name.getAccessibleContext().setAccessibleName("Scenario name"); id.getAccessibleContext().setAccessibleName("Process ID");
        arrival.getAccessibleContext().setAccessibleName("Arrival time"); burst.getAccessibleContext().setAccessibleName("Burst time");
    }
    private static void addInput(JPanel inputs, String text, JTextField field) {
        JLabel label = new JLabel(text);
        label.setLabelFor(field);
        inputs.add(label);
        inputs.add(field);
    }

    private void refreshInstructionPreview() {
        int processCount = editor.processes().size();
        boolean editing = table.getSelectedRowCount() == 1 && table.getSelectedRow() < processCount;
        int position = editing ? table.getSelectedRow() : processCount;
        if (position >= Limits.MAX_PROCESSES) {
            instructionPreview.setText("Select a row to preview changes.");
            return;
        }
        var parsed = ScenarioValidator.parseBurst(burst.getText());
        if (!parsed.ok()) {
            instructionPreview.setText("Enter a burst from 1 to 1000.");
            return;
        }
        ArithmeticLesson arithmetic = editing ? editor.processes().get(position).arithmetic() : null;
        if (arithmetic != null && parsed.value() != ArithmeticLesson.BURST) {
            instructionPreview.setText("An arithmetic lesson uses 3 CPU units.");
            return;
        }
        ProgramPreview program = arithmetic == null ? CpuLessonEngine.previewProgram(position, parsed.value())
                : CpuLessonEngine.previewProgram(arithmetic);
        String rowLabel = (editing ? "Update row " : "New process in row ") + (position + 1);
        String addHint = editing && processCount < Limits.MAX_PROCESSES
                ? "<br>Add appends at row " + (processCount + 1) + "." : "";
        instructionPreview.setText("<html><b>" + rowLabel + "</b><br>" + instructionSequence(program)
                + "<br>Start: memory X = " + program.initialData() + ", ACC = 0"
                + "<br><b>Finish: X = " + program.finalData() + ", ACC = " + program.finalAccumulator()
                + "</b>" + addHint + "</html>");
    }

    private static String instructionSequence(ProgramPreview program) {
        String tail = program.remainder().stream().map(Operation::name).collect(Collectors.joining(" → "));
        if (program.fullCycles() == 0) { return tail; }
        String cycle = program.cycle().stream().map(Operation::name).collect(Collectors.joining(" → "));
        String repeated = program.fullCycles() == 1 ? cycle : program.fullCycles() + " × (" + cycle + ")";
        return tail.isEmpty() ? repeated : repeated + "<br>then " + tail;
    }
    public boolean flushName() {
        List<ValidationError> errors = editor.setName(name.getText());
        if (!errors.isEmpty()) { error.setText(errors.get(0).message()); name.setText(editor.name()); }
        return errors.isEmpty();
    }
    private void commit(boolean editing) {
        clearErrors(); int row = table.getSelectedRow();
        ValidationResult<ProcessSpec> result = editing && row >= 0 ? editor.update(row, id.getText(), arrival.getText(), burst.getText())
                : editor.add(id.getText(), arrival.getText(), burst.getText());
        if (result.ok()) { clearForm(); }
        else {
            ValidationError first = result.errors().get(0); error.setText(first.message());
            JTextField field = switch (first.field()) { case "arrival_time" -> arrival; case "burst_time" -> burst; default -> id; };
            field.setBorder(BorderFactory.createLineBorder(new Color(0xB00020), 2)); field.requestFocusInWindow();
        }
    }
    private void clearErrors() { error.setText(" "); for (JTextField f : List.of(id, arrival, burst)) { f.setBorder(normalBorder); } }
    private void clearForm() {
        resetForm();
        id.requestFocusInWindow();
    }
    void resetForm() {
        clearErrors();
        table.clearSelection();
        id.setText(editor.suggestNextId());
        arrival.setText("0");
        burst.setText("1");
    }
    private void selectionChanged() {
        boolean single = table.getSelectedRowCount() == 1; int row = table.getSelectedRow();
        update.setEnabled(single); up.setEnabled(single && row > 0);
        down.setEnabled(single && row < editor.processes().size() - 1); delete.setEnabled(table.getSelectedRowCount() > 0);
        if (single && row < editor.processes().size()) {
            ProcessSpec p = editor.processes().get(row); id.setText(p.id());
            arrival.setText(Integer.toString(p.arrivalTime())); burst.setText(Integer.toString(p.burstTime()));
        }
        refreshInstructionPreview();
    }
    private void move(boolean upwards) {
        int row = table.getSelectedRow(); if (row < 0) { return; }
        boolean moved = upwards ? editor.moveUp(row) : editor.moveDown(row);
        if (moved) { int next = row + (upwards ? -1 : 1); table.setRowSelectionInterval(next, next); }
    }
    public void refresh() {
        name.setText(editor.name()); quantum.setText("Round Robin quantum: " + editor.quantum() + " (set in Simulator)");
        List<ProcessSpec> ps = editor.processes(); add.setEnabled(ps.size() < 100);
        add.setToolTipText(ps.size() == 100 ? "Maximum of 100 processes reached." : null);
        summary.setText(ps.isEmpty() ? "No processes yet. Use the form to add one, or choose Examples > Textbook example."
                : ps.size() + " processes | total burst " + ps.stream().mapToInt(ProcessSpec::burstTime).sum()
                    + " | arrivals " + ps.stream().mapToInt(ProcessSpec::arrivalTime).min().orElse(0) + "-"
                    + ps.stream().mapToInt(ProcessSpec::arrivalTime).max().orElse(0));
        selectionChanged();
    }
    static void bind(javax.swing.JComponent component, String key, String action, Runnable runnable) {
        component.getInputMap().put(KeyStroke.getKeyStroke(key), action);
        component.getActionMap().put(action, new AbstractAction() {
            @Override public void actionPerformed(ActionEvent e) { runnable.run(); }
        });
    }
}
