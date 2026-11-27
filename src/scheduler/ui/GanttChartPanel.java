package scheduler.ui;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.event.MouseEvent;
import java.util.HashMap;
import java.util.Map;
import javax.swing.JPanel;
import javax.swing.Scrollable;
import javax.swing.SwingConstants;
import scheduler.model.ExecutionSlice;
import scheduler.model.SimulationResult;
import scheduler.model.SliceKind;

/** Clip-limited, scrollable CPU timeline with static and playback modes (DES-04 section 5.3). */
public final class GanttChartPanel extends JPanel implements Scrollable {
    private SimulationResult result;
    private final Map<String, Color> colors = new HashMap<>();
    private double scale = 20;
    private int time;
    private boolean playback;
    private boolean upcoming = true;
    public GanttChartPanel() {
        setBackground(Color.WHITE); setToolTipText(""); setPreferredSize(new Dimension(600, 110));
    }
    public void setResult(SimulationResult value, boolean playbackMode) {
        result = value; playback = playbackMode; time = 0; colors.clear();
        for (int i = 0; i < value.scenario().processes().size(); i++) {
            colors.put(value.scenario().processes().get(i).id(), Palette.processColor(i));
        }
        String description = value.slices().size() > 50 ? value.slices().size() + " slices; see the Execution Slices table"
                : value.slices().stream().map(s -> label(s) + " " + s.start() + " to " + s.end())
                    .collect(java.util.stream.Collectors.joining(", "));
        getAccessibleContext().setAccessibleDescription(description); updateSize();
    }
    public void setTime(int value) { time = value; repaint(); }
    public void setUpcoming(boolean value) { upcoming = value; repaint(); }
    public void fit() {
        if (result == null) { return; }
        int width = getParent() == null ? 0 : getParent().getWidth();
        fitToWidth(width > 32 ? width : 600);
    }
    /** Uses one viewport width for all comparison charts, keeping their time axes on the same scale. */
    public void fitToWidth(int width) {
        if (result == null) { return; }
        scale = Math.max(4, Math.min(60, Math.floor((width - 32.0) / result.makespan()))); updateSize();
    }
    public void zoom(double factor) { scale = Math.max(1, Math.min(120, scale * factor)); updateSize(); }
    private void updateSize() {
        setPreferredSize(new Dimension(result == null ? 600 : (int) Math.ceil(result.makespan() * scale) + 32, 110));
        revalidate(); repaint();
    }
    private int x(int t) { return 16 + (int) Math.round(t * scale); }
    private static String label(ExecutionSlice s) { return s.kind() == SliceKind.IDLE ? "Idle" : s.processId(); }
    private int firstVisible(int target) {
        int lo = 0, hi = result.slices().size();
        while (lo < hi) {
            int mid = (lo + hi) >>> 1;
            if (x(result.slices().get(mid).end()) < target) { lo = mid + 1; } else { hi = mid; }
        }
        return lo;
    }
    @Override protected void paintComponent(Graphics graphics) {
        super.paintComponent(graphics);
        Graphics2D g = (Graphics2D) graphics.create();
        try {
            if (result == null) { g.drawString("Run a simulation to see the Gantt chart, ready queue and event log.", 16, 35); return; }
            g.setFont(getFont().deriveFont(Font.BOLD, Math.max(12f, getFont().getSize2D())));
            FontMetrics fm = g.getFontMetrics(); Rectangle clip = g.getClipBounds(); int lastLabelRight = -1;
            int endX = x(result.makespan()); String endText = Integer.toString(result.makespan());
            int endLeft = endX - fm.stringWidth(endText) / 2;
            for (int i = firstVisible(clip.x - 80); i < result.slices().size(); i++) {
                ExecutionSlice s = result.slices().get(i); int left = x(s.start()), right = x(s.end());
                if (left > clip.x + clip.width + 80) { break; }
                if (!playback || upcoming || s.start() < time) {
                    int solidRight = !playback ? right : x(Math.max(s.start(), Math.min(s.end(), time)));
                    if (playback && upcoming && solidRight < right) {
                        g.setColor(Palette.UPCOMING); g.fillRect(solidRight, 22, right - solidRight, 40);
                    }
                    Color color = s.kind() == SliceKind.IDLE ? Palette.IDLE : colors.get(s.processId());
                    g.setColor(color); g.fillRect(left, 22, solidRight - left, 40);
                    if (s.kind() == SliceKind.IDLE) {
                        g.setColor(new Color(0x8C8C8C));
                        int hatchStart = Math.max(left, clip.x - 40), hatchEnd = Math.min(solidRight, clip.x + clip.width);
                        Graphics2D hatch = (Graphics2D) g.create(); hatch.clipRect(left, 22, solidRight - left, 40);
                        for (int h = hatchStart - 40; h < hatchEnd; h += 8) { hatch.drawLine(h, 62, h + 40, 22); }
                        hatch.dispose();
                    }
                    int outlineRight = playback && !upcoming ? solidRight : right;
                    g.setColor(new Color(0x333333)); g.drawRect(left, 22, outlineRight - left, 40);
                    String text = label(s);
                    int textLeft = left + (outlineRight - left - fm.stringWidth(text)) / 2;
                    if (fm.stringWidth(text) + 6 <= outlineRight - left) {
                        g.setColor(Palette.UPCOMING_TEXT);
                        g.drawString(text, textLeft, 47);
                        Graphics2D solidText = (Graphics2D) g.create();
                        solidText.clipRect(left, 22, solidRight - left, 40);
                        solidText.setColor(Palette.labelColorFor(color)); solidText.drawString(text, textLeft, 47);
                        solidText.dispose();
                    }
                }
                g.setColor(Color.DARK_GRAY); g.drawLine(left, 63, left, 69);
                String text = Integer.toString(s.start()); int tw = fm.stringWidth(text), labelLeft = left - tw / 2;
                if (labelLeft > lastLabelRight + 5 && labelLeft + tw + 5 < endLeft) {
                    g.drawString(text, labelLeft, 86); lastLabelRight = labelLeft + tw;
                }
            }
            g.setColor(Color.DARK_GRAY); g.drawLine(endX, 63, endX, 69); g.drawString(endText, endLeft, 86);
            if (playback) {
                g.setColor(Palette.MARKER); int marker = x(time); g.fillRect(marker - 1, 16, 2, 57);
                g.drawString("t=" + time, marker + 3, 14);
            }
        } finally { g.dispose(); }
    }
    @Override public String getToolTipText(MouseEvent e) {
        if (result == null) { return null; }
        int index = firstVisible(e.getX());
        if (index >= result.slices().size()) { return null; }
        if (index < result.slices().size() && e.getX() == x(result.slices().get(index).end())) { index++; }
        if (index >= result.slices().size()) { return null; }
        ExecutionSlice s = result.slices().get(index);
        if (e.getX() < x(s.start()) || e.getX() >= x(s.end())) { return null; }
        return label(s) + ": [" + s.start() + ", " + s.end() + ") - " + s.length() + " time units";
    }
    @Override public Dimension getPreferredScrollableViewportSize() { return new Dimension(700, 110); }
    @Override public int getScrollableUnitIncrement(Rectangle r, int orientation, int direction) { return 30; }
    @Override public int getScrollableBlockIncrement(Rectangle r, int orientation, int direction) {
        return orientation == SwingConstants.HORIZONTAL ? r.width - 30 : r.height;
    }
    @Override public boolean getScrollableTracksViewportWidth() { return false; }
    @Override public boolean getScrollableTracksViewportHeight() { return true; }
}
