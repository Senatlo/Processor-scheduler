package scheduler.ui;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.FlowLayout;
import java.util.function.Consumer;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextField;
import scheduler.model.ArithmeticLesson;
import scheduler.model.CpuLessonSnapshot.Operation;

/** Inputs for a small arithmetic program in the existing simulator workspace. */
final class ArithmeticPanel extends JPanel {
    private final JTextField first = new JTextField("7", 7);
    private final JTextField second = new JTextField("5", 7);
    private final JComboBox<String> operation = new JComboBox<>(new String[]{"Add (+)", "Subtract (−)"});
    private final JLabel message = new JLabel("Enter two whole numbers from −9999 to 9999.");

    ArithmeticPanel(Consumer<ArithmeticLesson> runLesson) {
        super(new BorderLayout(0, 12));
        setBorder(BorderFactory.createEmptyBorder(12, 16, 12, 16));
        JPanel inputs = new JPanel(new FlowLayout(FlowLayout.LEADING, 8, 4));
        addInput(inputs, "First number", first);
        JLabel operator = new JLabel("Operation");
        operator.setLabelFor(operation);
        operation.getAccessibleContext().setAccessibleName("Arithmetic operation");
        inputs.add(operator);
        inputs.add(operation);
        addInput(inputs, "Second number", second);
        JButton run = WorkspaceTheme.primaryButton("Run lesson");
        run.addActionListener(event -> submit(runLesson));
        first.addActionListener(event -> submit(runLesson));
        second.addActionListener(event -> submit(runLesson));
        inputs.add(run);
        add(inputs, BorderLayout.NORTH);
        JPanel instructions = new JPanel(new BorderLayout(0, 8));
        message.setForeground(Palette.FLOW_MUTED);
        instructions.add(message, BorderLayout.NORTH);
        JLabel explanation = new JLabel("Press Play after the run loads to watch LOAD, the ALU operation, and STORE.");
        explanation.setForeground(Palette.FLOW_MUTED);
        explanation.setVerticalAlignment(JLabel.TOP);
        instructions.add(explanation, BorderLayout.CENTER);
        add(instructions, BorderLayout.CENTER);
    }

    private void submit(Consumer<ArithmeticLesson> runLesson) {
        JTextField input = first;
        ArithmeticLesson lesson;
        try {
            int left = ArithmeticLesson.parseOperand(first.getText());
            input = second;
            int right = ArithmeticLesson.parseOperand(second.getText());
            lesson = new ArithmeticLesson(operation.getSelectedIndex() == 0 ? Operation.ADD : Operation.SUB,
                    left, right);
        } catch (NumberFormatException invalid) {
            message.setText(input.getAccessibleContext().getAccessibleName()
                    + " must be a whole number from −9999 to 9999.");
            message.setForeground(new Color(0xB00020));
            input.requestFocusInWindow();
            input.selectAll();
            return;
        }
        message.setText("Enter two whole numbers from −9999 to 9999.");
        message.setForeground(Palette.FLOW_MUTED);
        runLesson.accept(lesson);
    }

    private static void addInput(JPanel panel, String label, JTextField field) {
        JLabel caption = new JLabel(label);
        caption.setLabelFor(field);
        field.getAccessibleContext().setAccessibleName(label);
        panel.add(caption);
        panel.add(field);
    }
}
