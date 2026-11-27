package scheduler.ui;

import java.awt.BorderLayout;
import java.awt.Insets;
import java.awt.GridLayout;
import java.util.function.Consumer;
import javax.swing.BorderFactory;
import javax.swing.DefaultListCellRenderer;
import javax.swing.JButton;
import javax.swing.JEditorPane;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTabbedPane;
import scheduler.model.ExampleWorkloads;

/** Offline help topics and teaching examples. */
public final class HelpPanel extends JPanel {
    private final JTabbedPane tabs = new JTabbedPane();
    private final JList<String> topics = new JList<>(HelpContent.TOPICS);
    public HelpPanel(Consumer<ExampleWorkloads.Example> load) {
        super(new BorderLayout()); setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
        JEditorPane help = new JEditorPane("text/html", HelpContent.html(0)); help.setEditable(false);
        help.putClientProperty(JEditorPane.HONOR_DISPLAY_PROPERTIES, true);
        help.setMargin(new Insets(10, 14, 10, 14));
        topics.setFixedCellHeight(29);
        topics.setSelectedIndex(0); topics.addListSelectionListener(e -> { if (topics.getSelectedIndex() >= 0) {
            help.setText(HelpContent.html(topics.getSelectedIndex())); help.setCaretPosition(0);
        } });
        JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, new JScrollPane(topics), new JScrollPane(help));
        split.setResizeWeight(0.2); tabs.addTab("Help Topics", split);
        JList<ExampleWorkloads.Example> examples = new JList<>(ExampleWorkloads.all().toArray(ExampleWorkloads.Example[]::new));
        examples.setFixedCellHeight(29);
        examples.setCellRenderer(new DefaultListCellRenderer() {
            @Override public java.awt.Component getListCellRendererComponent(JList<?> list, Object value, int index,
                    boolean selected, boolean focus) {
                return super.getListCellRendererComponent(list, value instanceof ExampleWorkloads.Example ex ? ex.name() : value,
                        index, selected, focus);
            }
        });
        JEditorPane details = new JEditorPane("text/plain", ""); details.setEditable(false);
        details.setMargin(new Insets(10, 14, 10, 14));
        examples.addListSelectionListener(e -> {
            var ex = examples.getSelectedValue(); if (ex == null) { return; }
            StringBuilder text = new StringBuilder(ex.description()).append("\n\nQuantum: ").append(ex.scenario().quantum())
                    .append("\n\nProcess ID\tArrival\tBurst\n");
            ex.scenario().processes().forEach(p -> text.append(p.id()).append('\t').append(p.arrivalTime()).append('\t').append(p.burstTime()).append('\n'));
            details.setText(text.toString()); details.setCaretPosition(0);
        });
        JPanel right = new JPanel(new BorderLayout(0, 8)); right.add(new JScrollPane(details));
        JButton button = WorkspaceTheme.primaryButton("Load Example");
        button.addActionListener(e -> { if (examples.getSelectedValue() != null) { load.accept(examples.getSelectedValue()); } });
        right.add(button, BorderLayout.SOUTH); JPanel examplePanel = new JPanel(new GridLayout(1, 2, 12, 12));
        examplePanel.add(new JScrollPane(examples)); examplePanel.add(right); tabs.addTab("Examples", examplePanel);
        examples.setSelectedIndex(0); add(tabs);
    }
    public void selectTopic(int index) { tabs.setSelectedIndex(0); topics.setSelectedIndex(index); }
}
