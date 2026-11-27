package scheduler.ui;

import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridLayout;
import java.awt.RenderingHints;
import java.awt.event.HierarchyEvent;
import java.util.Objects;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTabbedPane;
import javax.swing.Timer;
import javax.swing.table.DefaultTableModel;
import scheduler.controller.PlaybackController;
import scheduler.controller.PlaybackState;
import scheduler.engine.CpuLessonEngine;
import scheduler.model.CpuLessonSnapshot;
import scheduler.model.CpuLessonSnapshot.Operation;
import scheduler.model.CpuLessonSnapshot.ProcessContext;
import scheduler.model.CpuLessonSnapshot.Stage;
import scheduler.model.Formats;
import scheduler.model.SimulationResult;
import scheduler.model.TimelineSnapshot;

/** Individual CPU/RAM instruction stages, explicitly independent of scheduler timing (DES-08). */
public final class CpuMemoryPanel extends JPanel {
    private static final String FOLLOW = "Follow CPU";
    private static final long STAGE_NANOS = 2_000_000_000L;
    private final PlaybackController playback;
    private final JComboBox<String> process = new JComboBox<>(new String[]{FOLLOW});
    private final JButton next = new JButton("Step Instruction Stage");
    private final JButton play = new JButton("Play cycle");
    private final JButton reset = new JButton("Reset cycle");
    private final JCheckBox animate = new JCheckBox("Animate transfers", true);
    private final JLabel context = new JLabel("Run a simulation to inspect CPU and memory.");
    private final JLabel narration = new JLabel(" ");
    private final JLabel accumulator = new JLabel();
    private final JLabel dataValue = new JLabel();
    private final JLabel[] stages = new JLabel[5];
    private final Diagram diagram = new Diagram();
    private final JTabbedPane views = new JTabbedPane();
    private final DefaultTableModel code = table("Code address", "Instruction", "Selected CPU unit");
    private final DefaultTableModel memory = table("Owner", "X address", "Committed at t", "Cycle preview");
    private final DefaultTableModel saved = table("Process", "State", "Units done", "Saved PC", "Saved ACC", "Private X");
    private final Timer timer;
    private SimulationResult result;
    private TimelineSnapshot snapshot;
    private CpuLessonSnapshot lesson;
    private Stage stage = Stage.BEFORE;
    private boolean refreshing;
    private boolean autoplay;
    private Runnable cycleCompleted;
    private Runnable manualControl = () -> { };
    private long started;
    private long stageNanos = STAGE_NANOS;
    private double phaseProgress;

    public CpuMemoryPanel(PlaybackController playback) {
        super(new BorderLayout());
        this.playback = Objects.requireNonNull(playback, "playback");
        JPanel content = new JPanel(new BorderLayout(8, 8));
        content.setBackground(Palette.FLOW_BACKGROUND);
        content.setBorder(BorderFactory.createEmptyBorder(10, 12, 8, 12));
        content.setPreferredSize(new Dimension(940, 490));
        JPanel heading = new JPanel(new BorderLayout(4, 4));
        heading.setOpaque(false);
        JPanel instructionRow = new JPanel(new BorderLayout());
        instructionRow.setOpaque(false);
        context.setFont(context.getFont().deriveFont(Font.BOLD, 16f));
        context.setForeground(Palette.FLOW_TEXT);
        instructionRow.add(context);
        JPanel primaryControls = new JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.TRAILING, 6, 2));
        primaryControls.setOpaque(false);
        JButton options = new JButton("CPU Options");
        primaryControls.add(next); primaryControls.add(options);
        instructionRow.add(primaryControls, BorderLayout.EAST);
        heading.add(instructionRow, BorderLayout.NORTH);
        JPanel optionalControls = new JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.LEADING, 6, 2));
        optionalControls.setOpaque(false);
        JLabel inspect = new JLabel("Inspect");
        inspect.setLabelFor(process);
        optionalControls.add(inspect); optionalControls.add(process); optionalControls.add(play);
        optionalControls.add(reset); animate.setOpaque(false); optionalControls.add(animate);
        optionalControls.setVisible(false);
        options.addActionListener(event -> {
            boolean open = !optionalControls.isVisible();
            optionalControls.setVisible(open);
            options.setText(open ? "Hide CPU Options" : "CPU Options");
        });
        heading.add(optionalControls, BorderLayout.CENTER);
        JPanel phases = new JPanel(new GridLayout(1, 5, 6, 0));
        phases.setOpaque(false);
        for (int i = 0; i < stages.length; i++) {
            stages[i] = new JLabel((i + 1) + ". " + Stage.values()[i + 1].label(), JLabel.CENTER);
            stages[i].setOpaque(true);
            stages[i].setBorder(BorderFactory.createEmptyBorder(6, 6, 6, 6));
            phases.add(stages[i]);
        }
        JPanel stageGuide = new JPanel(new BorderLayout(0, 6));
        stageGuide.setOpaque(false);
        stageGuide.add(phases, BorderLayout.NORTH);
        narration.setOpaque(true);
        narration.setBackground(Palette.ACCENT_TINT);
        narration.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 3, 0, 0, Palette.FLOW_ACCENT),
                BorderFactory.createEmptyBorder(5, 10, 5, 10)));
        narration.setFont(narration.getFont().deriveFont(13f));
        narration.setForeground(Palette.FLOW_TEXT);
        narration.setPreferredSize(new Dimension(0, 60));
        JPanel stageSummary = new JPanel(new BorderLayout(6, 0));
        stageSummary.setOpaque(false);
        stageSummary.add(narration, BorderLayout.CENTER);
        JPanel values = new JPanel(new GridLayout(1, 2, 6, 0));
        values.setOpaque(false);
        values.setPreferredSize(new Dimension(340, 0));
        values.add(valueCard("ACC", "Accumulator value", accumulator));
        values.add(valueCard("RAM X", "RAM X value", dataValue));
        stageSummary.add(values, BorderLayout.EAST);
        stageGuide.add(stageSummary, BorderLayout.CENTER);
        heading.add(stageGuide, BorderLayout.SOUTH);
        content.add(heading, BorderLayout.NORTH);
        views.addTab("CPU datapath", diagram);
        JTabbedPane ram = new JTabbedPane();
        ram.addTab("Code RAM", new JScrollPane(WorkspaceTheme.table(code)));
        ram.addTab("Data RAM", new JScrollPane(WorkspaceTheme.table(memory)));
        ram.addTab("Saved process contexts", new JScrollPane(WorkspaceTheme.table(saved)));
        views.addTab("RAM & Contexts", ram);
        content.add(views, BorderLayout.CENTER);
        JPanel notes = new JPanel(new BorderLayout(4, 5));
        notes.setOpaque(false);
        JLabel boundary = new JLabel("<html><b>Teaching model:</b> 1 instruction per CPU unit. Micro-steps preview "
                + "[t,t+1) without advancing scheduler time.<br>Symbolic words, one accumulator, no pipeline/cache "
                + "or real timing. Short bursts may finish before STORE.</html>");
        boundary.setForeground(Palette.FLOW_MUTED);
        notes.add(boundary, BorderLayout.SOUTH);
        content.add(notes, BorderLayout.SOUTH);
        JScrollPane scroll = new JScrollPane(content);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.getVerticalScrollBar().setUnitIncrement(24);
        add(scroll);
        timer = new Timer(30, event -> tick());
        timer.setCoalesce(true);
        process.addActionListener(event -> { if (!refreshing) { manualControl.run(); resetCycle(); } });
        next.addActionListener(event -> { manualControl.run(); nextMicroStep(); });
        reset.addActionListener(event -> { manualControl.run(); resetCycle(); });
        play.addActionListener(event -> {
            if (cycleCompleted == null) { toggleCycle(); } else { manualControl.run(); }
        });
        animate.addActionListener(event -> {
            if (!animate.isSelected() && !autoplay) { timer.stop(); }
            diagram.repaint();
        });
        addHierarchyListener(event -> {
            if ((event.getChangeFlags() & HierarchyEvent.SHOWING_CHANGED) != 0 && !isShowing()) { stopCycle(); }
        });
        process.getAccessibleContext().setAccessibleName("CPU lesson process");
        getAccessibleContext().setAccessibleName("CPU and memory teaching lesson");
        refresh();
    }

    /** Consumes existing immutable scheduling data; changing time discards the prior micro-cycle preview. */
    public void setSnapshot(SimulationResult value, TimelineSnapshot at, PlaybackState playbackState) {
        boolean changed = result != value || snapshot == null || snapshot.time() != at.time();
        if (result != value) {
            String selected = (String) process.getSelectedItem();
            refreshing = true;
            process.removeAllItems(); process.addItem(FOLLOW);
            for (var spec : value.scenario().processes()) { process.addItem(spec.id()); }
            process.setSelectedItem(selected != null && value.scenario().processes().stream()
                    .anyMatch(spec -> spec.id().equals(selected)) ? selected : FOLLOW);
            refreshing = false;
        }
        result = value; snapshot = at;
        if (changed) { stopCycle(); stage = Stage.BEFORE; phaseProgress = 0; }
        if (playbackState == PlaybackState.PLAYING) { stopCycle(); }
        refresh();
    }

    public void clear() {
        stopCycle(); result = null; snapshot = null; lesson = null; stage = Stage.BEFORE;
        refreshing = true; process.removeAllItems(); process.addItem(FOLLOW); refreshing = false;
        refresh();
    }

    public void nextMicroStep() {
        if (lesson == null || !lesson.canExecute() || stage == Stage.WRITE_BACK) { return; }
        if (playback.canPause()) { playback.pause(); }
        stopCycle();
        stage = Stage.values()[stage.ordinal() + 1];
        phaseProgress = 0; started = System.nanoTime();
        refresh();
        if (animate.isSelected() && isShowing()) { timer.start(); }
    }

    private void toggleCycle() {
        if (autoplay) { tick(); stopCycle(); return; }
        if (lesson == null || !lesson.canExecute() || stage == Stage.WRITE_BACK) { return; }
        if (playback.canPause()) { playback.pause(); }
        startCycle();
    }

    private void startCycle() {
        if (stage == Stage.BEFORE) { stage = Stage.FETCH; phaseProgress = 0; }
        autoplay = true;
        started = System.nanoTime() - (long) (phaseProgress * stageNanos);
        refresh();
        timer.start();
    }

    void playGuidedCycle(String processId, int speedDelayMillis, boolean highlights, boolean resume, Runnable completed) {
        if (!resume || lesson == null || lesson.selected() == null || !processId.equals(lesson.selected().processId())) {
            showStage(processId, Stage.BEFORE);
        }
        if (lesson != null && lesson.canExecute()) {
            stageNanos = Math.max(250_000_000L, speedDelayMillis * 1_000_000L / (highlights ? 2 : 1));
            cycleCompleted = completed;
            startCycle();
        }
    }

    void showStage(String processId, Stage previewStage) {
        stopCycle();
        views.setSelectedComponent(diagram);
        refreshing = true;
        process.setSelectedItem(processId);
        refreshing = false;
        stage = previewStage;
        phaseProgress = 1;
        refresh();
    }

    void onManualControl(Runnable action) { manualControl = action; }

    public void resetCycle() { stopCycle(); stage = Stage.BEFORE; phaseProgress = 0; refresh(); }

    public void stopCycle() {
        timer.stop(); autoplay = false; play.setText("Play cycle");
        cycleCompleted = null;
        stageNanos = STAGE_NANOS;
        play.setEnabled(lesson != null && lesson.canExecute() && stage != Stage.WRITE_BACK);
    }

    private void tick() {
        phaseProgress = Math.min(1, (System.nanoTime() - started) / (double) stageNanos);
        if (phaseProgress >= 1) {
            if (autoplay && stage != Stage.WRITE_BACK) {
                stage = Stage.values()[stage.ordinal() + 1];
                started = System.nanoTime(); phaseProgress = 0; refresh();
            } else {
                Runnable completed = cycleCompleted;
                stopCycle();
                if (completed != null) { completed.run(); }
            }
        }
        diagram.repaint();
    }

    CpuLessonSnapshot lessonSnapshot() { return lesson; }
    boolean isCycleRunning() { return timer.isRunning(); }

    private static JPanel valueCard(String title, String accessibleName, JLabel value) {
        JPanel card = new JPanel(new BorderLayout(0, 2));
        card.setBackground(Palette.FLOW_SURFACE);
        card.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(Palette.FLOW_BORDER),
                BorderFactory.createEmptyBorder(5, 8, 5, 8)));
        JLabel caption = new JLabel(title);
        caption.setForeground(Palette.FLOW_MUTED);
        value.setFont(value.getFont().deriveFont(Font.BOLD));
        value.getAccessibleContext().setAccessibleName(accessibleName);
        card.add(caption, BorderLayout.NORTH);
        card.add(value, BorderLayout.CENTER);
        return card;
    }

    private static void showValue(JLabel label, int committed, int preview) {
        boolean changed = committed != preview;
        label.setText(changed ? committed + " → " + preview + " preview" : Integer.toString(committed));
        label.setForeground(changed ? Palette.FLOW_ACCENT : Palette.FLOW_TEXT);
    }

    private void refresh() {
        if (result == null || snapshot == null) {
            lesson = null; context.setText("Run a simulation to inspect CPU and memory.");
            narration.setText("Select CPU & Memory after running an example.");
            code.setRowCount(0); memory.setRowCount(0); saved.setRowCount(0);
        } else {
            String selected = (String) process.getSelectedItem();
            lesson = CpuLessonEngine.inspect(result, snapshot, FOLLOW.equals(selected) ? null : selected, stage);
            stage = lesson.stage();
            ProcessContext inspected = lesson.selected();
            if (inspected == null) {
                context.setText(snapshot.finished() ? "Simulation complete" : "CPU idle");
            } else {
                String detail = lesson.canExecute() ? lesson.instruction().text().replace("R0", "ACC")
                        : "Saved context · " + inspected.state().label();
                context.setText(inspected.processId() + " · " + detail);
            }
            String explanation = lesson.narration().replace("R0", "ACC")
                    .replace("Next micro-step", "Step Instruction Stage")
                    .replace("Scheduler Step", "Step Scheduler");
            narration.setText("<html>" + explanation + "</html>");
            populateTables();
            getAccessibleContext().setAccessibleDescription(context.getText() + ". " + lesson.narration()
                    + (lesson.registers() == null ? "" : ". PC " + Formats.address(lesson.registers().pc())
                    + ", IR " + lesson.registers().ir() + ", ACC " + lesson.registers().r0()
                    + ", MAR " + lesson.registers().mar() + ", MDR " + lesson.registers().mdr()
                    + ", ALU-out " + lesson.registers().aluOut() + ", committed X " + lesson.selected().dataValue()
                    + ", preview X " + lesson.registers().previewData()));
        }
        if (lesson == null || lesson.selected() == null) {
            accumulator.setText("—");
            dataValue.setText("—");
        } else {
            showValue(accumulator, lesson.selected().r0(), lesson.registers().r0());
            showValue(dataValue, lesson.selected().dataValue(), lesson.registers().previewData());
        }
        boolean available = lesson != null && lesson.canExecute();
        next.setEnabled(available && stage != Stage.WRITE_BACK);
        play.setEnabled(available && (autoplay || stage != Stage.WRITE_BACK));
        play.setText(autoplay ? "Pause cycle" : "Play cycle");
        reset.setEnabled(lesson != null && stage != Stage.BEFORE);
        for (int i = 0; i < stages.length; i++) {
            boolean active = stage.ordinal() == i + 1;
            boolean completed = stage.ordinal() > i + 1;
            stages[i].setToolTipText(completed ? Stage.values()[i + 1].label() + " complete" : null);
            stages[i].setBackground(active ? Palette.FLOW_ACCENT
                    : completed ? Palette.ACCENT_TINT : Palette.FLOW_SURFACE);
            stages[i].setForeground(active ? Color.WHITE : Palette.FLOW_TEXT);
            stages[i].setFont(stages[i].getFont().deriveFont(active ? Font.BOLD : Font.PLAIN));
        }
        diagram.repaint();
    }

    private void populateTables() {
        code.setRowCount(0); memory.setRowCount(0); saved.setRowCount(0);
        for (var word : lesson.code()) {
            code.addRow(new Object[]{Formats.address(word.address()), word.text(), word.current() ? "At scheduler t" : ""});
        }
        for (ProcessContext row : lesson.contexts()) {
            boolean selected = lesson.selected() != null && lesson.selected().processId().equals(row.processId());
            int preview = selected ? lesson.registers().previewData() : row.dataValue();
            memory.addRow(new Object[]{row.processId(), Formats.address(row.dataAddress()), row.dataValue(), preview});
            saved.addRow(new Object[]{row.processId(), row.state().label(), row.completedInstructions() + "/" + row.burst(),
                    Formats.address(row.pc()), row.r0(), row.dataValue()});
        }
    }

    @Override public void removeNotify() { stopCycle(); super.removeNotify(); }

    private static DefaultTableModel table(String... names) {
        return new DefaultTableModel(names, 0) {
            @Override public boolean isCellEditable(int row, int column) { return false; }
        };
    }

    private final class Diagram extends JPanel {
        Diagram() { setBackground(Palette.FLOW_BACKGROUND); setPreferredSize(new Dimension(940, 240)); }

        @Override protected void paintComponent(Graphics graphics) {
            super.paintComponent(graphics);
            Graphics2D g = (Graphics2D) graphics.create();
            try {
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                int ramX = 14, ramW = 265, cpuX = 435, cpuW = Math.max(470, getWidth() - cpuX - 14);
                boolean fetch = lesson != null && lesson.canExecute() && stage == Stage.FETCH;
                boolean memoryAccess = lesson != null && lesson.canExecute() && stage == Stage.MEMORY
                        && !lesson.instruction().operation().isArithmetic();
                boolean store = memoryAccess && lesson.instruction().operation() == Operation.STORE;
                block(g, ramX, 12, ramW, 210, "RAM · symbolic words", fetch || memoryAccess);
                block(g, cpuX, 12, cpuW, 210, "CPU · current-cycle preview", lesson != null && lesson.canExecute());
                drawRam(g, ramX, ramW);
                drawCpu(g, cpuX, cpuW);
                String address = lesson == null || lesson.registers() == null || lesson.registers().mar() == null
                        ? "address" : Formats.address(lesson.registers().mar());
                bus(g, ramX + ramW, cpuX, 73, "address bus", true, fetch || memoryAccess, address);
                bus(g, ramX + ramW, cpuX, 119, "control: " + (fetch || memoryAccess
                        ? store ? "WRITE" : "READ" : "idle"), true,
                        fetch || memoryAccess, store ? "WRITE" : "READ");
                String data = lesson == null || lesson.registers() == null ? "data" : fetch ? lesson.registers().ir()
                        : lesson.registers().mdr();
                bus(g, ramX + ramW, cpuX, 171, "data bus", store, fetch || memoryAccess, data);
            } finally { g.dispose(); }
        }

        private void drawRam(Graphics2D g, int x, int width) {
            g.setFont(getFont().deriveFont(11f)); g.setColor(Palette.FLOW_MUTED);
            if (lesson == null || lesson.selected() == null) {
                g.drawString("Choose a process / follow the CPU", x + 12, 65);
                g.drawString("Private data for every process is", x + 12, 110);
                g.drawString("listed in RAM & Contexts.", x + 12, 128);
                return;
            }
            ProcessContext selected = lesson.selected();
            g.drawString("Owner: " + selected.processId(), x + 12, 57);
            g.setColor(Palette.FLOW_TEXT); g.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 11));
            g.drawString("CODE " + Formats.address(selected.pc()), x + 12, 80);
            g.drawString(lesson.instruction() == null ? "(program completed)" : lesson.instruction().text(), x + 12, 98);
            g.drawLine(x + 12, 112, x + width - 12, 112);
            g.drawString("X @ " + Formats.address(selected.dataAddress()), x + 12, 135);
            g.drawString("Committed: " + selected.dataValue(), x + 12, 157);
            g.setFont(getFont().deriveFont(Font.BOLD, 14f));
            g.drawString("Cycle preview: " + lesson.registers().previewData(), x + 12, 182);
            g.setColor(Palette.FLOW_MUTED); g.setFont(getFont().deriveFont(10f));
            g.drawString("Preview commits on Step Scheduler.", x + 12, 207);
        }

        private void drawCpu(Graphics2D g, int x, int width) {
            int innerW = (width - 42) / 2, left = x + 14, right = left + innerW + 14;
            block(g, left, 47, innerW, 73, "Control unit / IR", stage == Stage.DECODE || stage == Stage.FETCH);
            block(g, right, 47, innerW, 73, "Register file", stage == Stage.WRITE_BACK);
            block(g, left, 131, innerW, 73, "ALU", stage == Stage.EXECUTE);
            block(g, right, 131, innerW, 73, "Memory interface", stage == Stage.MEMORY);
            if (lesson == null || lesson.registers() == null) { return; }
            var registers = lesson.registers();
            g.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 11)); g.setColor(Palette.FLOW_TEXT);
            g.drawString(registers.ir(), left + 9, 91);
            g.drawString("PC " + Formats.address(registers.pc()), right + 9, 86);
            g.setFont(getFont().deriveFont(Font.BOLD, 14f));
            g.drawString("ACC (Accumulator) " + registers.r0(), right + 9, 108);
            g.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 11));
            boolean arithmetic = lesson.instruction() != null && lesson.instruction().operation().isArithmetic();
            String alu = registers.aluOut() == null ? "(no result)" : arithmetic ? registers.aluOut().toString()
                    : Formats.address(registers.aluOut());
            g.drawString(arithmetic ? lesson.instruction().expression("ACC") : "address(X)", left + 9, 170);
            g.drawString("out: " + alu, left + 9, 190);
            g.drawString("MAR " + (registers.mar() == null ? "(empty)" : Formats.address(registers.mar())), right + 9, 169);
            String mdr = registers.mdr();
            g.drawString("MDR " + mdr, right + 9, 190);
            drawInternalTransfers(g, left, right, innerW);
            if (lesson.canExecute() && stage == Stage.WRITE_BACK) {
                g.setColor(Palette.FLOW_ACCENT); g.setStroke(new BasicStroke(2f));
                Operation operation = lesson.instruction().operation();
                if (operation.isArithmetic()) {
                    int bridge = left + innerW + 7;
                    g.drawLine(left + innerW, 167, bridge, 167);
                    g.drawLine(bridge, 167, bridge, 125);
                    g.drawLine(bridge, 125, right + innerW / 2, 125);
                }
                if (operation != Operation.STORE) {
                    g.drawLine(right + innerW / 2, operation == Operation.LOAD ? 131 : 125,
                            right + innerW / 2, 121);
                    g.drawLine(right + innerW / 2, 121, right + innerW / 2 - 4, 126);
                    if (animate.isSelected()) {
                        int target = right + innerW / 2;
                        double progress = transferProgress();
                        int packetX = target;
                        int packetY = 131 - (int) (10 * progress);
                        if (operation.isArithmetic()) {
                            int bridge = left + innerW + 7;
                            double distance = (target - bridge + 49) * progress;
                            packetX = left + innerW + (int) Math.min(7, distance)
                                    + (int) Math.max(0, distance - 49);
                            packetY = 167 - (int) Math.min(42, Math.max(0, distance - 7));
                        }
                        packet(g, packetX, packetY, Integer.toString(registers.r0()));
                    }
                } else {
                    g.setFont(getFont().deriveFont(10f)); g.drawString("PC+4; ACC retained", left + 9, 213);
                }
            }
        }

        private void drawInternalTransfers(Graphics2D g, int left, int right, int width) {
            if (!lesson.canExecute()) { return; }
            g.setColor(Palette.FLOW_ACCENT);
            g.setStroke(new BasicStroke(2f));
            Operation operation = lesson.instruction().operation();
            if (stage == Stage.DECODE) {
                g.drawLine(left + width, 84, right - 2, 84);
                g.drawLine(right - 2, 84, right - 6, 81);
                g.drawLine(right - 2, 84, right - 6, 87);
            } else if (stage == Stage.EXECUTE && operation.isArithmetic()) {
                int bridge = left + width + 7;
                g.drawLine(right, 95, bridge, 95);
                g.drawLine(bridge, 95, bridge, 167);
                g.drawLine(bridge, 167, left + width, 167);
                g.drawLine(left + width, 167, left + width + 4, 164);
                g.drawLine(left + width, 167, left + width + 4, 170);
                if (animate.isSelected()) {
                    int y = 95 + (int) (72 * transferProgress());
                    packet(g, bridge, y, Integer.toString(lesson.selected().r0()));
                }
            } else if (stage == Stage.EXECUTE
                    || (stage == Stage.MEMORY && operation == Operation.STORE)) {
                int x = stage == Stage.EXECUTE ? left + width / 2 : right + width / 2;
                g.drawLine(x, 120, x, 130);
                g.drawLine(x, 130, x - 3, 126);
                g.drawLine(x, 130, x + 3, 126);
            }
        }

        private void bus(Graphics2D g, int left, int right, int y, String label, boolean toRam,
                          boolean active, String packet) {
            g.setColor(active ? Palette.FLOW_ACCENT : Palette.FLOW_RAIL);
            g.setStroke(new BasicStroke(active ? 3f : 1f));
            g.drawLine(left + 2, y, right - 2, y);
            int head = toRam ? left + 3 : right - 3, direction = toRam ? 1 : -1;
            g.drawLine(head, y, head + direction * 7, y - 4);
            g.drawLine(head, y, head + direction * 7, y + 4);
            g.setFont(getFont().deriveFont(10f));
            g.drawString(label, left + (right - left - g.getFontMetrics().stringWidth(label)) / 2, y - 9);
            if (active && animate.isSelected()) {
                double progress = toRam ? 1 - transferProgress() : transferProgress();
                int center = left + 12 + (int) ((right - left - 24) * progress);
                packet(g, center, y, packet);
            }
        }

        private double transferProgress() {
            double travel = Math.min(1, phaseProgress * 1.5);
            return travel * travel * (3 - 2 * travel);
        }

        private void packet(Graphics2D g, int x, int y, String value) {
            g.setFont(getFont().deriveFont(Font.BOLD, 11f));
            int textWidth = g.getFontMetrics().stringWidth(value);
            int width = Math.max(32, textWidth + 14);
            g.setColor(Palette.FLOW_ACCENT);
            g.fillRoundRect(x - width / 2, y - 9, width, 18, 8, 8);
            g.setColor(Color.WHITE);
            g.drawString(value, x - textWidth / 2, y + 4);
        }

        private void block(Graphics2D g, int x, int y, int width, int height, String title, boolean active) {
            g.setColor(Palette.FLOW_SURFACE); g.fillRoundRect(x, y, width, height, 12, 12);
            g.setColor(active ? Palette.FLOW_ACCENT : Palette.FLOW_BORDER);
            g.setStroke(new BasicStroke(active ? 2f : 1f)); g.drawRoundRect(x, y, width, height, 12, 12);
            g.setColor(Palette.FLOW_TEXT); g.setFont(getFont().deriveFont(Font.BOLD, 12f));
            g.drawString(title, x + 9, y + 21);
        }
    }
}
