package scheduler.ui;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics;
import javax.swing.JPanel;
import scheduler.model.AlgorithmType;
import scheduler.model.ComparisonResult;
import scheduler.model.Formats;
import scheduler.model.SummaryMetrics;

/** Grouped average-time chart, including a defined all-zero scale. */
public final class BarChartPanel extends JPanel {
    private ComparisonResult result;
    public BarChartPanel() { setBackground(Color.WHITE); setPreferredSize(new Dimension(500, 300)); }
    public void setResult(ComparisonResult value) { result = value; repaint(); }
    @Override protected void paintComponent(Graphics g) {
        super.paintComponent(g); if (result == null) { return; }
        int left = 52, top = 32, bottom = getHeight() - 60, width = Math.max(180, getWidth() - 75);
        double[][] values = new double[3][3]; double max = 0;
        for (AlgorithmType type : AlgorithmType.values()) {
            SummaryMetrics s = result.results().get(type).summary();
            values[0][type.ordinal()] = s.averageWaiting(); values[1][type.ordinal()] = s.averageTurnaround();
            values[2][type.ordinal()] = s.averageResponse();
            max = Math.max(max, Math.max(s.averageWaiting(), Math.max(s.averageTurnaround(), s.averageResponse())));
        }
        max = max == 0 ? 1 : Math.ceil(max * 1.1);
        for (int i = 0; i <= 5; i++) {
            int y = bottom - (bottom - top) * i / 5; g.setColor(new Color(0xDDDDDD));
            g.drawLine(left, y, left + width, y); g.setColor(Color.DARK_GRAY);
            g.drawString(Formats.decimal2(max * i / 5), 2, y + 4);
        }
        String[] labels = {"Waiting", "Turnaround", "Response"};
        for (int group = 0; group < 3; group++) {
            int groupWidth = width / 3, barWidth = Math.max(8, groupWidth / 5);
            for (int alg = 0; alg < 3; alg++) {
                int x = left + group * groupWidth + alg * barWidth + 8;
                int height = (int) ((bottom - top) * values[group][alg] / max);
                g.setColor(Palette.processColor(alg)); g.fillRect(x, bottom - height, barWidth - 2, height);
                g.setColor(Color.BLACK); g.drawString(Formats.decimal2(values[group][alg]), x, bottom - height - 4);
            }
            g.drawString(labels[group], left + group * groupWidth + 10, bottom + 18);
        }
        for (int i = 0; i < 3; i++) {
            int x = left + i * 105; g.setColor(Palette.processColor(i)); g.fillRect(x, getHeight() - 23, 12, 12);
            g.setColor(Color.BLACK); g.drawString(AlgorithmType.values()[i].code(), x + 18, getHeight() - 12);
        }
    }
}
