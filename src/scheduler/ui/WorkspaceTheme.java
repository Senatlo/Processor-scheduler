package scheduler.ui;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.util.List;
import javax.swing.AbstractButton;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.LookAndFeel;
import javax.swing.JTable;
import javax.swing.UIManager;
import javax.swing.UnsupportedLookAndFeelException;
import javax.swing.border.Border;
import javax.swing.plaf.BorderUIResource;
import javax.swing.plaf.ColorUIResource;
import javax.swing.plaf.ComponentUI;
import javax.swing.plaf.FontUIResource;
import javax.swing.plaf.basic.BasicButtonUI;
import javax.swing.plaf.basic.BasicGraphicsUtils;
import javax.swing.plaf.basic.BasicScrollBarUI;
import javax.swing.plaf.metal.DefaultMetalTheme;
import javax.swing.plaf.metal.MetalLookAndFeel;
import javax.swing.table.TableModel;

/** Shared Swing styles for the workspace and its tools. */
public final class WorkspaceTheme {
    private static final String PRIMARY = "scheduler.primaryButton";

    private WorkspaceTheme() { }

    public static void install() throws UnsupportedLookAndFeelException {
        MetalLookAndFeel.setCurrentTheme(new DefaultMetalTheme() {
            @Override protected ColorUIResource getPrimary1() { return color(Palette.FLOW_ACCENT); }
            @Override protected ColorUIResource getPrimary2() { return color(Palette.FLOW_BORDER); }
            @Override protected ColorUIResource getPrimary3() { return color(Palette.ACCENT_TINT); }
            @Override protected ColorUIResource getSecondary1() { return color(Palette.FLOW_RAIL); }
            @Override protected ColorUIResource getSecondary2() { return color(Palette.FLOW_BORDER); }
            @Override protected ColorUIResource getSecondary3() { return color(Palette.FLOW_BACKGROUND); }
        });
        UIManager.setLookAndFeel(new MetalLookAndFeel());
        FontUIResource body = new FontUIResource("Segoe UI", Font.PLAIN, 13);
        for (String component : List.of("Label", "Button", "CheckBox", "RadioButton", "ComboBox",
                "Spinner", "TextField", "FormattedTextField", "TextArea", "EditorPane", "List",
                "Table", "TableHeader", "TabbedPane", "Menu", "MenuItem", "MenuBar", "PopupMenu",
                "ToolTip", "OptionPane", "TitledBorder")) {
            UIManager.put(component + ".font", body);
            putColor(component + ".foreground", Palette.FLOW_TEXT);
        }
        UIManager.put("ButtonUI", ButtonStyle.class.getName());
        UIManager.put("ScrollBarUI", ScrollStyle.class.getName());
        UIManager.put("Button.border", new BorderUIResource.EmptyBorderUIResource(5, 10, 5, 10));
        UIManager.put("TableHeader.font", new FontUIResource(body.deriveFont(Font.BOLD)));
        UIManager.put("ScrollBar.width", 13);
        UIManager.put("SplitPane.dividerSize", 8);
        putColor("Panel.background", Palette.FLOW_BACKGROUND);
        putColor("Viewport.background", Palette.FLOW_SURFACE);
        putColor("MenuBar.background", Palette.FLOW_SURFACE);
        putColor("TableHeader.background", Palette.ACCENT_TINT);
        putColor("Table.gridColor", Palette.FLOW_BORDER);
        for (String component : List.of("ComboBox", "TextField", "FormattedTextField", "EditorPane", "List", "Table",
                "MenuItem", "PopupMenu")) {
            putColor(component + ".background", Palette.FLOW_SURFACE);
            putColor(component + ".selectionBackground", Palette.ACCENT_TINT);
            putColor(component + ".selectionForeground", Palette.FLOW_TEXT);
        }
    }

    static JButton primaryButton(String label) {
        JButton button = new JButton(label);
        button.putClientProperty(PRIMARY, Boolean.TRUE);
        button.setFont(button.getFont().deriveFont(Font.BOLD));
        return button;
    }

    static Border sectionBorder(String title) {
        return BorderFactory.createTitledBorder(BorderFactory.createLineBorder(Palette.FLOW_BORDER),
                title, 0, 0, UIManager.getFont("Label.font").deriveFont(Font.BOLD), Palette.FLOW_TEXT);
    }

    static JTable table(TableModel model) {
        JTable table = new JTable(model);
        table.setRowHeight(Math.max(24, table.getFont().getSize() + 9));
        table.setIntercellSpacing(new Dimension(10, 1));
        table.setShowVerticalLines(false);
        return table;
    }

    private static ColorUIResource color(Color value) { return new ColorUIResource(value); }

    private static void putColor(String key, Color value) { UIManager.put(key, color(value)); }

    public static final class ButtonStyle extends BasicButtonUI {
        public static ComponentUI createUI(JComponent component) { return new ButtonStyle(); }

        @Override protected void installDefaults(AbstractButton button) {
            super.installDefaults(button);
            LookAndFeel.installProperty(button, "opaque", false);
            LookAndFeel.installProperty(button, "rolloverEnabled", true);
        }

        @Override public void update(Graphics graphics, JComponent component) {
            AbstractButton button = (AbstractButton) component;
            boolean primary = isPrimary(button);
            boolean hovered = button.getModel().isRollover() || button.getModel().isPressed();
            Graphics2D surface = (Graphics2D) graphics.create();
            try {
                surface.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                surface.setColor(!button.isEnabled() ? Palette.FLOW_BACKGROUND
                        : primary ? (hovered ? Palette.MASTHEAD : Palette.FLOW_ACCENT)
                        : hovered ? Palette.ACCENT_TINT : Palette.FLOW_SURFACE);
                surface.fillRoundRect(0, 0, button.getWidth() - 1, button.getHeight() - 1, 9, 9);
                surface.setColor(button.hasFocus() ? Palette.FLOW_ACCENT : Palette.FLOW_BORDER);
                surface.drawRoundRect(0, 0, button.getWidth() - 1, button.getHeight() - 1, 9, 9);
                if (button.hasFocus()) {
                    surface.setColor(primary ? Color.WHITE : Palette.FLOW_ACCENT);
                    surface.drawRoundRect(2, 2, button.getWidth() - 5, button.getHeight() - 5, 7, 7);
                }
            } finally { surface.dispose(); }
            paint(graphics, component);
        }

        @Override protected void paintText(Graphics graphics, AbstractButton button, Rectangle bounds, String text) {
            graphics.setColor(!button.isEnabled() ? Palette.FLOW_MUTED
                    : isPrimary(button) ? Color.WHITE : Palette.FLOW_TEXT);
            BasicGraphicsUtils.drawStringUnderlineCharAt(graphics, text, button.getDisplayedMnemonicIndex(),
                    bounds.x + getTextShiftOffset(), bounds.y + graphics.getFontMetrics().getAscent() + getTextShiftOffset());
        }

        private static boolean isPrimary(AbstractButton button) {
            return Boolean.TRUE.equals(button.getClientProperty(PRIMARY));
        }
    }

    public static final class ScrollStyle extends BasicScrollBarUI {
        public static ComponentUI createUI(JComponent component) { return new ScrollStyle(); }

        @Override protected JButton createDecreaseButton(int orientation) { return hiddenArrow(); }
        @Override protected JButton createIncreaseButton(int orientation) { return hiddenArrow(); }

        private static JButton hiddenArrow() {
            JButton button = new JButton();
            button.setPreferredSize(new Dimension(0, 0));
            button.setFocusable(false);
            return button;
        }

        @Override protected void paintTrack(Graphics graphics, JComponent component, Rectangle bounds) {
            graphics.setColor(Palette.FLOW_BACKGROUND);
            graphics.fillRect(bounds.x, bounds.y, bounds.width, bounds.height);
        }

        @Override protected void paintThumb(Graphics graphics, JComponent component, Rectangle bounds) {
            if (bounds.isEmpty() || !component.isEnabled()) { return; }
            Graphics2D thumb = (Graphics2D) graphics.create();
            try {
                thumb.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                thumb.setColor(isDragging || isThumbRollover() ? Palette.FLOW_ACCENT : Palette.FLOW_RAIL);
                thumb.fillRoundRect(bounds.x + 2, bounds.y + 2, bounds.width - 4, bounds.height - 4, 8, 8);
            } finally { thumb.dispose(); }
        }
    }
}
