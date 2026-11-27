package scheduler.ui;

import java.awt.Component;
import java.util.List;
import javax.swing.JOptionPane;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import scheduler.engine.InvalidScenarioException;
import scheduler.model.ValidationError;
import scheduler.storage.ScenarioFormatException;
import scheduler.storage.StorageException;

/** Common confirmation and bounded error dialogs from DES-04 sections 7 and 10. */
public final class Dialogs {
    private Dialogs() { }
    public static boolean confirm(Component parent, String text) {
        return JOptionPane.showOptionDialog(parent, text, "Confirm", JOptionPane.YES_NO_OPTION,
                JOptionPane.QUESTION_MESSAGE, null, new String[]{"No", "Yes"}, "No") == 1;
    }
    public static int unsaved(Component parent, String name) {
        return JOptionPane.showOptionDialog(parent, "Save changes to '" + name + "' before continuing?",
                "Unsaved Changes", JOptionPane.DEFAULT_OPTION, JOptionPane.QUESTION_MESSAGE, null,
                new String[]{"Save", "Don't Save", "Cancel"}, "Save");
    }
    public static void errors(Component parent, String title, List<ValidationError> errors) {
        StringBuilder text = new StringBuilder();
        errors.stream().limit(20).forEach(e -> text.append(e.message()).append('\n'));
        if (errors.size() > 20) { text.append("and ").append(errors.size() - 20).append(" more"); }
        message(parent, title, text.toString());
    }
    public static void failure(Component parent, String title, Throwable t) {
        if (t instanceof ScenarioFormatException e) { errors(parent, title, e.errors()); }
        else if (t instanceof InvalidScenarioException e) { errors(parent, "Invalid Input", e.errors()); }
        else if (t instanceof StorageException e) { message(parent, title, e.userMessage()); }
    }
    public static void message(Component parent, String title, String text) {
        JTextArea area = new JTextArea(text, Math.min(14, text.split("\n").length + 1), 70);
        area.setEditable(false); area.setLineWrap(true); area.setWrapStyleWord(true); area.setCaretPosition(0);
        JOptionPane.showMessageDialog(parent, new JScrollPane(area), title, JOptionPane.ERROR_MESSAGE);
    }
}
