package scheduler.ui;

import java.awt.Color;

/** Accessible process and algorithm colours from DES-04 section 5.1. */
public final class Palette {
    private static final Color[] COLORS = {new Color(0x0072B2), new Color(0xE69F00), new Color(0x009E73),
        new Color(0xF0E442), new Color(0x56B4E9), new Color(0xD55E00), new Color(0xCC79A7)};
    public static final Color IDLE = new Color(0xD9D9D9);
    public static final Color UPCOMING = new Color(0xF2F2F2);
    public static final Color UPCOMING_TEXT = new Color(0x595959);
    public static final Color MARKER = new Color(0xC00000);
    public static final Color FLOW_BACKGROUND = new Color(0xF1F6F3);
    public static final Color FLOW_SURFACE = Color.WHITE;
    public static final Color FLOW_TEXT = new Color(0x142E29);
    public static final Color FLOW_MUTED = new Color(0x45625A);
    public static final Color FLOW_BORDER = new Color(0xCDDDD4);
    public static final Color FLOW_RAIL = new Color(0x648579);
    public static final Color FLOW_ACCENT = new Color(0x006B55);
    public static final Color ACCENT_TINT = new Color(0xE0F1E9);
    public static final Color MASTHEAD = new Color(0x123C33);
    private Palette() { }
    public static Color processColor(int index) { return COLORS[Math.floorMod(index, COLORS.length)]; }
    public static Color labelColorFor(Color fill) {
        return contrast(fill, Color.BLACK) >= contrast(fill, Color.WHITE) ? Color.BLACK : Color.WHITE;
    }
    public static double contrast(Color a, Color b) {
        double x = luminance(a), y = luminance(b);
        return (Math.max(x, y) + 0.05) / (Math.min(x, y) + 0.05);
    }
    private static double luminance(Color c) {
        return 0.2126 * channel(c.getRed()) + 0.7152 * channel(c.getGreen()) + 0.0722 * channel(c.getBlue());
    }
    private static double channel(int c) {
        double s = c / 255.0;
        return s <= 0.04045 ? s / 12.92 : Math.pow((s + 0.055) / 1.055, 2.4);
    }
}
