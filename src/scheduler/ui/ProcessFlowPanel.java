package scheduler.ui;

import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.event.HierarchyEvent;
import java.awt.event.MouseEvent;
import java.awt.geom.Path2D;
import java.awt.geom.Point2D;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.LongSupplier;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.Scrollable;
import javax.swing.Timer;
import scheduler.controller.PlaybackSpeed;
import scheduler.controller.PlaybackState;
import scheduler.model.ProcessMetrics;
import scheduler.model.ProcessSpec;
import scheduler.model.ProcessStatus;
import scheduler.model.SimulationResult;
import scheduler.model.TimelineSnapshot;
import scheduler.ui.ProcessFlowModel.Station;
import scheduler.ui.ProcessFlowModel.Transfer;

/** Snapshot stations with presentation-only event motion; never advances the scheduling clock. */
public final class ProcessFlowPanel extends JPanel {
    private static final int TRANSFER_MILLIS = 900;
    private static final int READING_HOLD_MILLIS = 250;
    private final LongSupplier nanos;
    private final Timer renderer;
    private final FlowCanvas canvas = new FlowCanvas();
    private final JLabel caption = new JLabel("Run a simulation, then Play or Step to follow each process.");
    private final JLabel hint = new JLabel("Cards show the state at the clock time; moving markers replay its events.");
    private final JCheckBox animate = new JCheckBox("Animate transfers", true);
    private final JButton replay = new JButton("Replay transfers");
    private String followedProcess;

    void highlightFollowedProcess(String id) {
        followedProcess = id;
        repaint();
    }
    private final Map<String, Color> colors = new HashMap<>();
    private final Map<String, ProcessSpec> specs = new HashMap<>();
    private final Map<String, Integer> completionTimes = new HashMap<>();
    private SimulationResult result;
    private ProcessFlowModel model;
    private PlaybackState state = PlaybackState.IDLE;
    private int delayMs = PlaybackSpeed.HALF.delayMs();
    private boolean active;
    private boolean frozen;
    private boolean automatic;
    private boolean settleNext;
    private long lastNanos;
    private long elapsedNanos;
    private long durationNanos = TRANSFER_MILLIS * 1_000_000L;

    public ProcessFlowPanel() { this(System::nanoTime); }

    /** Clock seam keeps render-progress tests deterministic without sleeping on the EDT. */
    ProcessFlowPanel(LongSupplier nanos) {
        super(new BorderLayout(8, 4));
        this.nanos = Objects.requireNonNull(nanos, "nanos");
        setBackground(Palette.FLOW_SURFACE);
        setBorder(BorderFactory.createEmptyBorder(13, 14, 9, 14));
        JPanel header = new JPanel(new BorderLayout());
        header.setOpaque(false);
        JLabel title = new JLabel("Process Flow");
        title.setForeground(Palette.FLOW_TEXT);
        title.setFont(title.getFont().deriveFont(Font.BOLD, 20f));
        header.add(title, BorderLayout.WEST);
        JPanel controls = new JPanel();
        controls.setOpaque(false);
        animate.setOpaque(false);
        animate.setForeground(Palette.FLOW_TEXT);
        controls.add(animate);
        controls.add(replay);
        header.add(controls, BorderLayout.EAST);
        add(header, BorderLayout.NORTH);
        JScrollPane scroll = new JScrollPane(canvas);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.getViewport().setBackground(Palette.FLOW_BACKGROUND);
        scroll.setVerticalScrollBarPolicy(JScrollPane.VERTICAL_SCROLLBAR_NEVER);
        add(scroll, BorderLayout.CENTER);
        JPanel footer = new JPanel(new BorderLayout(0, 4));
        footer.setOpaque(false);
        caption.setForeground(Palette.FLOW_TEXT);
        caption.setPreferredSize(new Dimension(600, 30));
        hint.setForeground(Palette.FLOW_MUTED);
        hint.setFont(hint.getFont().deriveFont(11f));
        footer.add(caption, BorderLayout.CENTER);
        footer.add(hint, BorderLayout.SOUTH);
        add(footer, BorderLayout.SOUTH);
        renderer = new Timer(16, event -> advanceAnimation());
        renderer.setCoalesce(true);
        animate.addActionListener(event -> setAnimationEnabled(animate.isSelected()));
        replay.addActionListener(event -> replayTransfers());
        replay.setEnabled(false);
        addHierarchyListener(event -> {
            if ((event.getChangeFlags() & HierarchyEvent.SHOWING_CHANGED) != 0) {
                stopAnimation();
            }
        });
        setPreferredSize(new Dimension(1000, 345));
        getAccessibleContext().setAccessibleName("Process flow visualization");
    }

    /** Station values settle immediately; only markers interpolate the trace's events into this instant. */
    public void setSnapshot(SimulationResult next, TimelineSnapshot snapshot, PlaybackState nextState, int delay) {
        Objects.requireNonNull(next, "result");
        Objects.requireNonNull(snapshot, "snapshot");
        Objects.requireNonNull(nextState, "state");
        boolean changedResult = result != next;
        boolean changedTime = model == null || model.time() != snapshot.time();
        boolean singleStep = !changedResult && model != null && snapshot.time() == model.time() + 1;
        PlaybackState previousState = state;
        state = nextState;
        delayMs = delay;
        if (changedResult) { loadColors(next); }
        result = next;
        if (changedResult || changedTime) {
            model = ProcessFlowModel.from(next, snapshot);
            stopAnimation();
            if (singleStep && !settleNext && nextState != PlaybackState.READY) {
                replayTransfers(nextState == PlaybackState.PLAYING || previousState == PlaybackState.PLAYING);
            }
            settleNext = false;
        } else if (previousState == PlaybackState.READY && state == PlaybackState.PLAYING) {
            replayTransfers(true);
        } else if (active && automatic) {
            if (previousState == PlaybackState.PLAYING && state == PlaybackState.PAUSED) {
                advanceAnimation();
                frozen = true;
                renderer.stop();
            } else if (state == PlaybackState.PLAYING && frozen) {
                frozen = false;
                lastNanos = nanos.getAsLong();
                if (isShowing()) { renderer.start(); }
            }
            long budget = transferBudget(true);
            if (durationNanos != budget) {
                elapsedNanos = (long) (progress() * budget);
                durationNanos = budget;
            }
        }
        updateDescription();
        canvas.repaint();
    }

    private void loadColors(SimulationResult next) {
        colors.clear();
        specs.clear();
        completionTimes.clear();
        for (int i = 0; i < next.scenario().processes().size(); i++) {
            ProcessSpec spec = next.scenario().processes().get(i);
            colors.put(spec.id(), Palette.processColor(i));
            specs.put(spec.id(), spec);
        }
        for (ProcessMetrics row : next.processMetrics()) {
            completionTimes.put(row.processId(), row.completionTime());
        }
    }

    public void replayTransfers() { replayTransfers(state == PlaybackState.PLAYING); }

    private void replayTransfers(boolean automaticReplay) {
        beginReplay(automaticReplay, automaticReplay);
    }

    int replayGuidedTransfers(boolean resume) {
        if (resume && active && frozen) {
            frozen = false;
            lastNanos = nanos.getAsLong();
            if (isShowing()) { renderer.start(); }
            updateDescription();
        } else {
            beginReplay(false, true);
        }
        return active ? millisBeforeAdvance() : 350;
    }

    void pauseGuidedReplay() {
        advanceAnimation();
        if (active) {
            frozen = true;
            renderer.stop();
            updateDescription();
            canvas.repaint();
        }
    }

    int millisBeforeAdvance() {
        return active ? (int) ((durationNanos - elapsedNanos + 999_999L) / 1_000_000L) + READING_HOLD_MILLIS : 0;
    }

    private void beginReplay(boolean automaticReplay, boolean scaleBySpeed) {
        if (!animate.isSelected() || model == null || model.transfers().isEmpty()) { return; }
        automatic = automaticReplay;
        frozen = false;
        active = true;
        elapsedNanos = 0;
        durationNanos = transferBudget(scaleBySpeed);
        lastNanos = nanos.getAsLong();
        if (isShowing()) { renderer.start(); }
        updateDescription();
        canvas.repaint();
    }

    private long transferBudget(boolean scaleBySpeed) {
        int millisPerTransfer = scaleBySpeed
                ? Math.max(180, TRANSFER_MILLIS * delayMs / PlaybackSpeed.HALF.delayMs()) : TRANSFER_MILLIS;
        return (long) millisPerTransfer * model.transfers().size() * 1_000_000L;
    }

    /** Invoked by the Swing rendering timer; package visibility supports deterministic clock tests. */
    void advanceAnimation() {
        if (!active || frozen) { return; }
        long now = nanos.getAsLong();
        elapsedNanos = Math.min(durationNanos, elapsedNanos + Math.max(0, now - lastNanos));
        lastNanos = now;
        if (elapsedNanos >= durationNanos) { active = false; renderer.stop(); }
        updateDescription();
        canvas.repaint();
    }

    double progress() { return Math.min(1, (double) elapsedNanos / durationNanos); }
    boolean hasPendingTransfers() { return active; }
    ProcessFlowModel flowModel() { return model; }

    public void setAnimationEnabled(boolean enabled) {
        animate.setSelected(enabled);
        if (!enabled) { stopAnimation(); }
        updateDescription();
    }

    /** Called before explicit Reset or Skip so even a one-unit jump settles without travelling markers. */
    public void settleNextUpdate() { settleNext = true; stopAnimation(); }

    public void stopAnimation() {
        renderer.stop();
        active = false;
        frozen = false;
        elapsedNanos = durationNanos;
        updateDescription();
        canvas.repaint();
    }

    public void clear() {
        stopAnimation();
        result = null;
        model = null;
        state = PlaybackState.IDLE;
        settleNext = false;
        updateDescription();
        canvas.repaint();
    }

    @Override public void removeNotify() { stopAnimation(); super.removeNotify(); }

    private Transfer currentTransfer() {
        if (!active || model == null || model.transfers().isEmpty()) { return null; }
        int index = Math.min(model.transfers().size() - 1, (int) (progress() * model.transfers().size()));
        return model.transfers().get(index);
    }

    private void updateDescription() {
        replay.setEnabled(model != null && !model.transfers().isEmpty() && animate.isSelected());
        if (model == null) {
            caption.setText("Run a simulation, then Play or Step to follow each process.");
            getAccessibleContext().setAccessibleDescription("No simulation loaded.");
            return;
        }
        Transfer transfer = currentTransfer();
        String explanation = transfer == null ? transferSummary() : transfer.message();
        caption.setText("<html><b>Transfers into t=" + model.time() + ":</b> " + explanation
                + (frozen ? " (paused)" : "") + "</html>");
        StringBuilder description = new StringBuilder("Snapshot at time " + model.time() + ". ");
        for (Station station : Station.values()) {
            description.append(station).append(": ");
            for (ProcessStatus process : model.at(station)) { description.append(process.processId()).append(' '); }
            description.append(". ");
        }
        description.append("CPU ").append(model.cpuLabel()).append(". ");
        for (Transfer event : model.transfers()) { description.append(event.message()).append(' '); }
        getAccessibleContext().setAccessibleDescription(description.toString());
    }

    private String transferSummary() {
        if (model.transfers().isEmpty()) {
            return "No transfer at this instant. CPU " + model.cpuLabel().toLowerCase(java.util.Locale.ROOT) + ".";
        }
        return model.transfers().stream().map(event -> event.processId() + " "
                + event.eventType().name().toLowerCase(java.util.Locale.ROOT))
                .collect(java.util.stream.Collectors.joining("  /  "))
                + (animate.isSelected() ? ". Replay to follow the arrows." : ". Animation off.");
    }

    private final class FlowCanvas extends JPanel implements Scrollable {
        private static final int TOP = 32;
        private static final int GAP = 54;
        private static final int MARGIN = 12;
        private static final String[] TITLES = {"Arrivals", "Ready Queue", "CPU", "Completed"};
        private static final String[] NOTES = {"Not arrived yet", "Front / next pick first", "Execution", "In finish order"};

        FlowCanvas() {
            setBackground(Palette.FLOW_BACKGROUND);
            setPreferredSize(new Dimension(1000, 246));
            setToolTipText("");
        }

        private Rectangle card(int index) {
            int width = (Math.max(900, getWidth()) - MARGIN * 2 - GAP * 3) / 4;
            int height = Math.max(108, Math.min(166, getHeight() - 80));
            return new Rectangle(MARGIN + index * (width + GAP), TOP, width, height);
        }

        private int transferY() { return TOP + Math.min(86, card(0).height / 2 + 14); }
        private int returnY() { return Math.min(TOP + card(0).height + 22, getHeight() - 23); }

        @Override protected void paintComponent(Graphics graphics) {
            super.paintComponent(graphics);
            Graphics2D g = (Graphics2D) graphics.create();
            try {
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                g.setFont(getFont().deriveFont(11f));
                g.setColor(Palette.FLOW_MUTED);
                if (model != null) {
                    g.drawString("Time " + model.time() + "  ·  " + result.algorithm().displayName(), MARGIN, 17);
                }
                for (int i = 0; i < 3; i++) { drawConnector(g, i); }
                if (model != null && model.roundRobin()) { drawReturn(g); }
                for (Station station : Station.values()) { drawStation(g, station); }
                if (currentTransfer() != null) { drawMovingMarker(g, currentTransfer()); }
            } finally { g.dispose(); }
        }

        private void drawConnector(Graphics2D g, int index) {
            Rectangle from = card(index), to = card(index + 1);
            int y = transferY();
            g.setStroke(new BasicStroke(2f));
            g.setColor(Palette.FLOW_RAIL);
            g.drawLine(from.x + from.width, y, to.x - 5, y);
            arrow(g, to.x - 5, y, 1, 0);
            String text = new String[]{"arrive", "dispatch", "finish"}[index];
            g.setFont(getFont().deriveFont(10f));
            g.drawString(text, from.x + from.width + (GAP - g.getFontMetrics().stringWidth(text)) / 2, y - 12);
        }

        private void drawReturn(Graphics2D g) {
            Rectangle ready = card(1), cpu = card(2);
            int x1 = cpu.x + cpu.width / 2, x2 = ready.x + ready.width / 2;
            int bottom = TOP + cpu.height;
            int returnY = returnY();
            g.setColor(Palette.FLOW_RAIL);
            g.setStroke(new BasicStroke(1.5f));
            g.drawLine(x1, bottom, x1, returnY);
            g.drawLine(x1, returnY, x2, returnY);
            g.drawLine(x2, returnY, x2, bottom + 5);
            arrow(g, x2, bottom + 5, 0, -1);
            g.setFont(getFont().deriveFont(11f));
            String label = "Quantum expired → back of queue";
            g.drawString(label, (x1 + x2 - g.getFontMetrics().stringWidth(label)) / 2,
                    Math.min(returnY + 19, getHeight() - 4));
        }

        private void drawStation(Graphics2D g, Station station) {
            Rectangle box = card(station.ordinal());
            boolean running = station == Station.CPU && model != null && !model.cpu().isEmpty();
            g.setColor(running ? Palette.ACCENT_TINT : Palette.FLOW_SURFACE);
            g.fillRoundRect(box.x, box.y, box.width, box.height, 18, 18);
            g.setStroke(new BasicStroke(running ? 2f : 1f));
            g.setColor(running ? Palette.FLOW_ACCENT : Palette.FLOW_BORDER);
            g.drawRoundRect(box.x, box.y, box.width, box.height, 18, 18);
            g.setFont(getFont().deriveFont(Font.BOLD, 14f));
            g.setColor(Palette.FLOW_TEXT);
            g.drawString(TITLES[station.ordinal()], box.x + 14, box.y + 26);
            List<ProcessStatus> processes = model == null ? List.of() : model.at(station);
            String count = Integer.toString(processes.size());
            g.setFont(getFont().deriveFont(Font.BOLD, 12f));
            g.drawString(count, box.x + box.width - 15 - g.getFontMetrics().stringWidth(count), box.y + 26);
            g.setFont(getFont().deriveFont(10f));
            g.setColor(Palette.FLOW_MUTED);
            g.drawString(NOTES[station.ordinal()], box.x + 14, box.y + 44);
            if (station == Station.CPU) { drawCpu(g, box, processes); return; }
            if (processes.isEmpty()) {
                g.setFont(getFont().deriveFont(12f));
                g.drawString(station == Station.ARRIVALS ? "No pending arrivals"
                        : station == Station.READY ? "Queue empty" : "None completed yet", box.x + 14,
                        box.y + Math.min(90, box.height - 24));
            }
            int chipWidth = (box.width - 36) / 2;
            int capacity = 2 * Math.max(1, Math.min(3, (box.height - 72) / 30));
            for (int i = 0; i < Math.min(capacity, processes.size()); i++) {
                drawChip(g, processes.get(i).processId(), box.x + 14 + (i % 2) * (chipWidth + 8),
                        box.y + 58 + (i / 2) * 30, chipWidth, 24);
            }
            if (processes.size() > capacity) {
                g.setColor(Palette.FLOW_MUTED);
                g.setFont(getFont().deriveFont(10f));
                g.drawString("+" + (processes.size() - capacity) + " more · see state table",
                        box.x + 14, box.y + box.height - 8);
            }
        }

        private void drawCpu(Graphics2D g, Rectangle box, List<ProcessStatus> processes) {
            g.setColor(Palette.FLOW_TEXT);
            g.setFont(getFont().deriveFont(Font.BOLD, box.height < 140 ? 21f : 25f));
            String label = processes.isEmpty() ? model == null ? "Ready" : model.cpuLabel()
                    : processes.get(0).processId();
            label = ellipsis(label, g.getFontMetrics(), box.width - 28);
            int labelY = Math.min(89, box.height - 38);
            g.drawString(label, box.x + 14, box.y + labelY);
            if (processes.isEmpty()) {
                g.setFont(getFont().deriveFont(11f));
                g.setColor(Palette.FLOW_MUTED);
                g.drawString(model == null ? "Run a simulation" : "No process on CPU",
                        box.x + 14, box.y + labelY + 20);
                return;
            }
            ProcessStatus process = processes.get(0);
            int burst = specs.get(process.processId()).burstTime();
            g.setFont(getFont().deriveFont(11f));
            g.setColor(Palette.FLOW_MUTED);
            g.drawString(process.remaining() + " / " + burst + " units remaining",
                    box.x + 14, box.y + labelY + 20);
            g.setColor(Palette.FLOW_BORDER);
            g.fillRoundRect(box.x + 14, box.y + box.height - 12, box.width - 28, 8, 8, 8);
            g.setColor(colors.get(process.processId()));
            int executed = (box.width - 28) * (burst - process.remaining()) / burst;
            g.fillRoundRect(box.x + 14, box.y + box.height - 12, executed, 8, 8, 8);
        }

        private void drawChip(Graphics2D g, String id, int x, int y, int width, int height) {
            Color fill = colors.getOrDefault(id, Palette.FLOW_ACCENT);
            g.setColor(fill);
            g.fillRoundRect(x, y, width, height, 9, 9);
            if (id.equals(followedProcess)) {
                Graphics2D outline = (Graphics2D) g.create();
                outline.setColor(Palette.FLOW_TEXT);
                outline.setStroke(new BasicStroke(2f));
                outline.drawRoundRect(x - 2, y - 2, width + 4, height + 4, 10, 10);
                outline.dispose();
            }
            g.setColor(Palette.labelColorFor(fill));
            g.setFont(getFont().deriveFont(Font.BOLD, 12f));
            String text = ellipsis(id, g.getFontMetrics(), width - 12);
            g.drawString(text, x + (width - g.getFontMetrics().stringWidth(text)) / 2, y + height / 2 + 4);
        }

        private void drawMovingMarker(Graphics2D g, Transfer transfer) {
            Rectangle from = card(transfer.from().ordinal()), to = card(transfer.to().ordinal());
            List<Point2D.Double> points;
            if (transfer.eventType() == scheduler.model.EventType.REQUEUE) {
                points = List.of(point(from.getCenterX(), from.getMaxY()), point(from.getCenterX(), returnY()),
                        point(to.getCenterX(), returnY()), point(to.getCenterX(), to.getMaxY()));
            } else {
                points = List.of(point(from.getMaxX() - 10, transferY()), point(to.x + 10, transferY()));
            }
            double scaled = progress() * model.transfers().size();
            double fraction = scaled - Math.floor(scaled);
            fraction = Math.min(1, fraction / 0.85);
            fraction = fraction * fraction * (3 - 2 * fraction);
            Point2D.Double position = along(points, fraction);
            g.setColor(Palette.FLOW_ACCENT);
            g.setStroke(new BasicStroke(3f));
            Path2D path = new Path2D.Double();
            path.moveTo(points.get(0).x, points.get(0).y);
            for (int i = 1; i < points.size(); i++) { path.lineTo(points.get(i).x, points.get(i).y); }
            g.draw(path);
            drawChip(g, transfer.processId(), (int) position.x - 27, (int) position.y - 13, 54, 26);
        }

        @Override public String getToolTipText(MouseEvent event) {
            if (model == null) { return "Run a simulation to inspect the process flow."; }
            for (Station station : Station.values()) {
                if (card(station.ordinal()).contains(event.getPoint())) {
                    StringBuilder text = new StringBuilder("<html><b>" + TITLES[station.ordinal()] + "</b>");
                    for (ProcessStatus process : model.at(station)) {
                        text.append("<br>").append(process.processId()).append(": ");
                        if (station == Station.ARRIVALS) {
                            text.append("arrival ").append(specs.get(process.processId()).arrivalTime());
                        } else if (station == Station.COMPLETED) {
                            text.append("completed ").append(completionTimes.get(process.processId()));
                        } else { text.append(process.remaining()).append(" units remaining"); }
                    }
                    return text.append("</html>").toString();
                }
            }
            return "Moving markers replay recorded transfers; station cards show the final snapshot.";
        }

        @Override public Dimension getPreferredScrollableViewportSize() { return new Dimension(1000, 246); }
        @Override public int getScrollableUnitIncrement(Rectangle r, int orientation, int direction) { return 32; }
        @Override public int getScrollableBlockIncrement(Rectangle r, int orientation, int direction) {
            return Math.max(32, r.width - 32);
        }
        @Override public boolean getScrollableTracksViewportWidth() {
            return getParent() != null && getParent().getWidth() >= 900;
        }
        @Override public boolean getScrollableTracksViewportHeight() { return true; }
    }

    private static void arrow(Graphics2D g, int x, int y, int dx, int dy) {
        Path2D triangle = new Path2D.Double();
        triangle.moveTo(x, y);
        triangle.lineTo(x - dx * 7 - dy * 4, y - dy * 7 + dx * 4);
        triangle.lineTo(x - dx * 7 + dy * 4, y - dy * 7 - dx * 4);
        triangle.closePath();
        g.fill(triangle);
    }

    private static Point2D.Double point(double x, double y) { return new Point2D.Double(x, y); }

    private static Point2D.Double along(List<Point2D.Double> points, double fraction) {
        double length = 0;
        for (int i = 1; i < points.size(); i++) { length += points.get(i - 1).distance(points.get(i)); }
        double remaining = length * fraction;
        for (int i = 1; i < points.size(); i++) {
            Point2D.Double a = points.get(i - 1), b = points.get(i);
            double segment = a.distance(b);
            if (remaining <= segment) {
                double ratio = segment == 0 ? 0 : remaining / segment;
                return point(a.x + (b.x - a.x) * ratio, a.y + (b.y - a.y) * ratio);
            }
            remaining -= segment;
        }
        return points.get(points.size() - 1);
    }

    private static String ellipsis(String text, FontMetrics metrics, int width) {
        if (metrics.stringWidth(text) <= width) { return text; }
        int end = text.length();
        while (end > 0 && metrics.stringWidth(text.substring(0, end) + "…") > width) { end--; }
        return text.substring(0, end) + "…";
    }
}
