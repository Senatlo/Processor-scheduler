package scheduler.ui;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics;
import java.util.List;
import javax.swing.JPanel;

/** Ready process IDs are always printed as text, in queue order. */
public final class ReadyQueuePanel extends JPanel {
    private List<String> queue = List.of();
    public ReadyQueuePanel() { setPreferredSize(new Dimension(400, 55)); setBackground(Color.WHITE); }
    public void setQueue(List<String> value) {
        queue = List.copyOf(value); setPreferredSize(new Dimension(Math.max(400, queue.size() * 95), 55));
        getAccessibleContext().setAccessibleDescription(queue.isEmpty() ? "(empty)" : String.join(", ", queue));
        revalidate(); repaint();
    }
    @Override protected void paintComponent(Graphics g) {
        super.paintComponent(g);
        if (queue.isEmpty()) { g.drawString("(empty)", 12, 30); }
        for (int i = 0; i < queue.size(); i++) {
            int x = 10 + i * 95; g.setColor(new Color(0xF2F2F2)); g.fillRect(x, 8, 85, 36);
            g.setColor(Color.DARK_GRAY); g.drawRect(x, 8, 85, 36); g.drawString(queue.get(i), x + 8, 31);
        }
    }
}
