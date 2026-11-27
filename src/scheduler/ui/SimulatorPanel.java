package scheduler.ui;

import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Point;
import java.util.HashSet;
import java.util.Objects;
import java.util.Set;
import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSpinner;
import javax.swing.JSplitPane;
import javax.swing.JTabbedPane;
import javax.swing.JTable;
import javax.swing.Timer;
import javax.swing.SpinnerNumberModel;
import javax.swing.table.DefaultTableCellRenderer;
import scheduler.controller.AppController;
import scheduler.controller.PlaybackController;
import scheduler.controller.PlaybackSpeed;
import scheduler.model.AlgorithmType;
import scheduler.model.CpuLessonSnapshot.Stage;
import scheduler.model.Formats;
import scheduler.model.ExecutionSlice;
import scheduler.model.ProcessState;
import scheduler.model.SimulationResult;
import scheduler.model.SliceKind;
import scheduler.model.SummaryMetrics;
import scheduler.model.TimelineSnapshot;

/** Simulation results and playback controls share one immutable engine result. */
public final class SimulatorPanel extends JPanel {
    private final AppController app;
    private final SchedulerFrame frame;
    private final JComboBox<AlgorithmType> algorithm = new JComboBox<>(AlgorithmType.values());
    private final JSpinner quantum;
    private final JLabel quantumLabel = new JLabel("Quantum");
    private final JButton run = WorkspaceTheme.primaryButton("Run Simulation"), save = new JButton("Save to History");
    private final JButton play = WorkspaceTheme.primaryButton("Play"), pause = new JButton("Pause");
    private final JButton previous = new JButton("Previous"), next = new JButton("Next");
    private final JButton playSchedule = new JButton("Play Schedule"), step = new JButton("Step Scheduler"), reset = new JButton("Reset");
    private final JButton end = new JButton("Skip to End");
    private final JLabel showing = new JLabel(), stale = new JLabel(), clock = new JLabel("Time: 0 / 0"), cpu = new JLabel();
    private final JPanel playbackControls = new JPanel();
    private final JPanel setup;
    private final JPanel moreControls = toolbarGroup(FlowLayout.LEADING);
    private final JPanel sectionLinks = toolbarGroup(FlowLayout.TRAILING);
    private final JButton setupToggle = new JButton("Setup");
    private final JButton moreToggle = new JButton("More Playback");
    private final JLabel summary = new JLabel(), queueHeading = new JLabel("Ready queue (front -> back)");
    private final GanttChartPanel gantt = new GanttChartPanel();
    private final ReadyQueuePanel queue = new ReadyQueuePanel();
    private final ProcessFlowPanel flow = new ProcessFlowPanel();
    private Component focusedSection = flow;
    private final CpuMemoryPanel cpuMemory;
    private final JPanel page = new JPanel();
    private final JPanel timelineResults = new JPanel(new BorderLayout(0, 8));
    private final JScrollPane pageScroll = new JScrollPane(page);
    private final JComboBox<String> watchedProcess = new JComboBox<>();
    private final JButton watch = new JButton("Watch Process");
    private final JButton watchHighlights = new JButton("Watch Highlights");
    private final JLabel journey = new JLabel();
    private final Timer watchDelay = new Timer(850, event -> continueWatch());
    private enum WatchMode { NONE, PROCESS, ALL, HIGHLIGHTS }
    private WatchMode watchMode = WatchMode.NONE;
    private final Set<String> demonstrated = new HashSet<>();
    private boolean watchingInstruction;
    private boolean completed;
    private final MetricsTableModel metrics = new MetricsTableModel();
    private final SlicesTableModel slices = new SlicesTableModel();
    private final ProcessStateTableModel states = new ProcessStateTableModel();
    private final EventLogTableModel events = new EventLogTableModel();
    private final JTable eventTable = WorkspaceTheme.table(events);
    private SimulationResult displayed;
    private final PlaybackTimer timer;
    public SimulatorPanel(AppController app, SchedulerFrame frame) {
        super(new BorderLayout(8, 8)); this.app = app; this.frame = frame;
        cpuMemory = new CpuMemoryPanel(app.playback());
        cpuMemory.onManualControl(() -> {
            stopWatch();
            focusedSection = cpuMemory;
            refreshWatchButtons();
        });
        setBackground(Palette.FLOW_BACKGROUND);
        setBorder(BorderFactory.createEmptyBorder(9, 12, 8, 12));
        quantum = new JSpinner(new SpinnerNumberModel(app.editor().quantum(), 1, 1000, 1));
        quantum.setLocale(java.util.Locale.ROOT); quantum.setEditor(new JSpinner.NumberEditor(quantum, "0"));
        quantum.getAccessibleContext().setAccessibleName("Round Robin quantum");
        algorithm.setRenderer(new javax.swing.DefaultListCellRenderer() {
            @Override public Component getListCellRendererComponent(javax.swing.JList<?> list, Object value,
                    int index, boolean selected, boolean focus) {
                Object label = value;
                if (value instanceof AlgorithmType a) {
                    label = a == AlgorithmType.RR ? a.displayName() : a.code();
                }
                return super.getListCellRendererComponent(list, label, index, selected, focus);
            }
        });
        JPanel top = new JPanel();
        top.setLayout(new BoxLayout(top, BoxLayout.Y_AXIS));
        top.setOpaque(false);
        JPanel controls = toolbarGroup(FlowLayout.LEADING);
        JLabel algorithmLabel = new JLabel("Algorithm");
        algorithmLabel.setLabelFor(algorithm);
        algorithmLabel.setForeground(Palette.FLOW_MUTED);
        quantumLabel.setLabelFor(quantum);
        quantumLabel.setForeground(Palette.FLOW_MUTED);
        controls.add(algorithmLabel); controls.add(algorithm); controls.add(quantumLabel);
        controls.add(quantum); controls.add(run);
        setup = frame.workspaceToolbar(controls);
        setup.setAlignmentX(Component.LEFT_ALIGNMENT);
        top.add(setup);

        JPanel playback = toolbarGroup(FlowLayout.LEADING);
        playback.add(previous); playback.add(play); playback.add(pause); playback.add(next);
        play.setToolTipText("Automatically follow processes into the CPU and memory.");
        previous.setToolTipText("Go back one walkthrough step.");
        next.setToolTipText("Go forward one walkthrough step.");
        JComboBox<PlaybackSpeed> speeds = new JComboBox<>(PlaybackSpeed.values());
        speeds.setSelectedItem(app.playback().speed()); speeds.setRenderer(new javax.swing.DefaultListCellRenderer() {
            @Override public Component getListCellRendererComponent(javax.swing.JList<?> list, Object value,
                    int index, boolean selected, boolean focus) {
                return super.getListCellRendererComponent(list, value instanceof PlaybackSpeed s ? s.label() : value,
                        index, selected, focus);
            }
        });
        JLabel speedLabel = new JLabel("Speed");
        speedLabel.setLabelFor(speeds);
        speeds.setToolTipText("Base playback pace. The scheduler waits for visible transfers to finish.");
        playback.add(speedLabel); playback.add(speeds);
        JPanel playbackState = toolbarGroup(FlowLayout.TRAILING);
        clock.setFont(clock.getFont().deriveFont(Font.BOLD));
        clock.setForeground(Palette.FLOW_ACCENT);
        clock.setOpaque(true);
        clock.setBackground(Palette.ACCENT_TINT);
        clock.setBorder(BorderFactory.createEmptyBorder(5, 8, 5, 8));
        cpu.setForeground(Palette.FLOW_MUTED);
        playbackState.add(clock); playbackState.add(cpu); playbackState.add(setupToggle); playbackState.add(moreToggle);
        setupToggle.addActionListener(e -> setSetupOpen(!setup.isVisible()));
        moreToggle.addActionListener(e -> setMoreOpen(!moreControls.isVisible()));
        JPanel playbackRow = new JPanel(new BorderLayout());
        playbackRow.setOpaque(false);
        playbackRow.add(playback, BorderLayout.WEST);
        playbackRow.add(playbackState, BorderLayout.EAST);
        moreControls.add(playSchedule); moreControls.add(step);
        moreControls.add(reset); moreControls.add(end); moreControls.add(save);
        JLabel watchLabel = new JLabel("Follow");
        watchLabel.setLabelFor(watchedProcess);
        moreControls.add(watchLabel); moreControls.add(watchedProcess); moreControls.add(watch);
        moreControls.add(watchHighlights);
        watchHighlights.setToolTipText("Play one instruction per process and jump over the remaining CPU units.");
        setMoreOpen(false);
        playbackControls.setLayout(new BorderLayout());
        playbackControls.setBackground(Palette.FLOW_SURFACE);
        playbackControls.setAlignmentX(Component.LEFT_ALIGNMENT);
        playbackControls.add(playbackRow, BorderLayout.NORTH);
        playbackControls.add(moreControls, BorderLayout.SOUTH);
        top.add(playbackControls);
        JPanel messageRow = new JPanel(new BorderLayout(12, 0));
        messageRow.setOpaque(false);
        messageRow.setAlignmentX(Component.LEFT_ALIGNMENT);
        messageRow.setBorder(BorderFactory.createEmptyBorder(4, 8, 4, 8));
        showing.setForeground(Palette.FLOW_MUTED);
        journey.setForeground(Palette.FLOW_TEXT);
        stale.setForeground(Palette.FLOW_ACCENT);
        messageRow.add(showing, BorderLayout.CENTER);
        messageRow.add(sectionLinks, BorderLayout.EAST);
        JPanel notices = new JPanel(new BorderLayout());
        notices.setOpaque(false);
        notices.add(stale, BorderLayout.NORTH);
        notices.add(journey, BorderLayout.SOUTH);
        messageRow.add(notices, BorderLayout.SOUTH);
        setJourney("");
        top.add(messageRow);
        add(top, BorderLayout.NORTH);
        JPanel chart = new JPanel(new BorderLayout()); chart.add(new JScrollPane(gantt));
        JPanel zoom = new JPanel(); JButton fit = new JButton("Fit"), in = new JButton("Zoom In"), out = new JButton("Zoom Out");
        JCheckBox upcoming = new JCheckBox("Show upcoming slices", true);
        zoom.add(fit); zoom.add(in); zoom.add(out); zoom.add(upcoming); chart.add(zoom, BorderLayout.NORTH);
        JPanel ready = new JPanel(new BorderLayout()); ready.add(queueHeading, BorderLayout.NORTH); ready.add(new JScrollPane(queue));
        JSplitPane stateSplit = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, ready, new JScrollPane(WorkspaceTheme.table(states)));
        stateSplit.setResizeWeight(0.45); stateSplit.setPreferredSize(new java.awt.Dimension(700, 130));
        JPanel timeline = new JPanel(new BorderLayout(4, 8)); timeline.add(chart, BorderLayout.NORTH); timeline.add(stateSplit);
        JTabbedPane details = new JTabbedPane(); eventTable.setAutoResizeMode(JTable.AUTO_RESIZE_LAST_COLUMN);
        eventTable.getColumnModel().getColumn(0).setPreferredWidth(45); eventTable.getColumnModel().getColumn(1).setPreferredWidth(140);
        eventTable.getColumnModel().getColumn(2).setPreferredWidth(900); details.addTab("Event Log", new JScrollPane(eventTable));
        JPanel resultPanel = new JPanel(new BorderLayout(4, 4)); resultPanel.add(new JScrollPane(WorkspaceTheme.table(metrics)));
        resultPanel.add(summary, BorderLayout.SOUTH); details.addTab("Results", resultPanel);
        details.addTab("Execution Slices", new JScrollPane(WorkspaceTheme.table(slices)));
        timelineResults.add(timeline, BorderLayout.CENTER);
        details.setPreferredSize(new java.awt.Dimension(700, 170));
        timelineResults.add(details, BorderLayout.SOUTH);
        page.setLayout(new BoxLayout(page, BoxLayout.Y_AXIS));
        page.setBackground(Palette.FLOW_BACKGROUND);
        addSection(sectionLinks, flow, "Process Flow", 345);
        addSection(sectionLinks, cpuMemory, "CPU & Memory", 515);
        addSection(sectionLinks, timelineResults, "Timeline and Results", 520);
        pageScroll.setBorder(BorderFactory.createEmptyBorder());
        pageScroll.getViewport().setBackground(Palette.FLOW_BACKGROUND);
        pageScroll.getVerticalScrollBar().setUnitIncrement(24);
        pageScroll.getAccessibleContext().setAccessibleName("Simulation page");
        add(pageScroll, BorderLayout.CENTER);
        eventTable.setDefaultRenderer(Object.class, new DefaultTableCellRenderer() {
            @Override public Component getTableCellRendererComponent(JTable table, Object value, boolean selected,
                    boolean focus, int row, int col) {
                Component c = super.getTableCellRendererComponent(table, value, selected, focus, row, col);
                c.setFont(table.getFont().deriveFont((Integer) events.getValueAt(row, 0) == app.playback().time()
                        ? Font.BOLD : Font.PLAIN)); return c;
            }
        });
        run.addActionListener(e -> runSimulation()); save.addActionListener(e -> frame.saveSimulationHistory());
        algorithm.addActionListener(e -> refresh()); quantum.addChangeListener(e -> app.editor().setQuantum((Integer) quantum.getValue()));
        play.addActionListener(e -> togglePlay()); pause.addActionListener(e -> pausePlayback());
        previous.addActionListener(e -> previousCheckpoint()); next.addActionListener(e -> nextCheckpoint());
        playSchedule.addActionListener(e -> toggleSchedulePlayback()); step.addActionListener(e -> stepScheduler());
        watchDelay.setRepeats(false);
        watchedProcess.addActionListener(e -> {
            stopWatch();
            flow.highlightFollowedProcess(null);
        });
        watch.addActionListener(e -> toggleWatch(WatchMode.PROCESS));
        watchHighlights.addActionListener(e -> toggleWatch(WatchMode.HIGHLIGHTS));
        reset.addActionListener(e -> resetPlayback()); end.addActionListener(e -> skipToEnd());
        speeds.addActionListener(e -> app.playback().setSpeed((PlaybackSpeed) speeds.getSelectedItem()));
        upcoming.addActionListener(e -> gantt.setUpcoming(upcoming.isSelected()));
        fit.addActionListener(e -> gantt.fit()); in.addActionListener(e -> gantt.zoom(2)); out.addActionListener(e -> gantt.zoom(0.5));
        app.addChangeListener(this::refresh);
        app.playback().addChangeListener(this::playbackChanged);
        timer = new PlaybackTimer(app.playback(), flow::millisBeforeAdvance);
        refresh();
    }

    private static JPanel toolbarGroup(int alignment) {
        JPanel group = new JPanel(new FlowLayout(alignment, 6, 4));
        group.setOpaque(false);
        return group;
    }

    private void setSetupOpen(boolean open) {
        setup.setVisible(open);
        setupToggle.setText(open ? "Hide Setup" : "Setup");
    }

    private void setMoreOpen(boolean open) {
        moreControls.setVisible(open);
        moreToggle.setText(open ? "Hide Playback Options" : "More Playback");
    }

    private void setJourney(String message) {
        journey.setText(message);
        journey.setVisible(!message.isEmpty());
    }

    private void addSection(JPanel shortcuts, JPanel content, String name, int height) {
        JPanel section = new JPanel(new BorderLayout());
        section.setBorder(content == flow ? BorderFactory.createLineBorder(Palette.FLOW_BORDER)
                : WorkspaceTheme.sectionBorder(name));
        section.add(content);
        section.setPreferredSize(new java.awt.Dimension(960, height));
        section.setMaximumSize(new java.awt.Dimension(Integer.MAX_VALUE, height));
        section.setMinimumSize(new java.awt.Dimension(0, height));
        page.add(section);
        JButton shortcut = new JButton(name);
        shortcut.addActionListener(event -> {
            if (watchMode == WatchMode.NONE) {
                if (content == cpuMemory && app.playback().canPause()) { app.playback().pause(); }
                if (content != cpuMemory) { cpuMemory.stopCycle(); }
                if (content != flow) { flow.stopAnimation(); }
            }
            scrollToSection(content);
        });
        shortcuts.add(shortcut);
    }
    public AlgorithmType selectedAlgorithm() { return (AlgorithmType) algorithm.getSelectedItem(); }
    public void selectAlgorithm(AlgorithmType value) { algorithm.setSelectedItem(value); }
    public boolean flushQuantum() {
        if (selectedAlgorithm() != AlgorithmType.RR) { return true; }
        var parsed = scheduler.engine.ScenarioValidator.parseQuantum(((JSpinner.DefaultEditor) quantum.getEditor()).getTextField().getText());
        if (!parsed.ok()) { Dialogs.errors(this, "Invalid Input", parsed.errors()); return false; }
        quantum.setValue(parsed.value()); return true;
    }
    public void runSimulation() {
        if (!run.isEnabled() || !frame.flushSimulationEditor()) { return; }
        stopWatch();
        var snapshot = app.editor().snapshot(); AlgorithmType selected = selectedAlgorithm();
        frame.task(() -> app.simulate(snapshot, selected), r -> {
            app.acceptSimulation(r); frame.showTab(1);
            scrollToSection(flow);
            frame.status("Simulation complete: " + r.algorithm().code() + ", makespan " + r.makespan() + ".");
        }, "Invalid Input", false, false);
    }
    public void togglePlay() {
        if (watchMode != WatchMode.NONE || app.playback().canPause()) {
            pausePlayback();
        } else if (app.playback().canStep()) {
            toggleWatch(WatchMode.ALL);
        }
    }

    private void pausePlayback() {
        if (watchMode != WatchMode.NONE) { stopWatch(true); }
        else { app.playback().pause(); }
    }

    private void toggleSchedulePlayback() {
        stopWatch();
        PlaybackController p = app.playback(); if (p.canPause()) { p.pause(); } else { p.play(); }
    }

    private void nextCheckpoint() {
        stopForNavigation();
        PlaybackController playback = app.playback();
        TimelineSnapshot snapshot = playback.snapshot();
        String id = snapshot.runningProcessId();
        Stage current = isCpuFocused() ? inspectedStage(id) : Stage.BEFORE;
        if (id != null && current != Stage.WRITE_BACK) {
            cpuMemory.showStage(id, current);
            scrollToSection(cpuMemory);
            cpuMemory.nextMicroStep();
        } else if (playback.step()) {
            TimelineSnapshot after = playback.snapshot();
            if (id != null && id.equals(after.runningProcessId()) && flow.flowModel().transfers().isEmpty()) {
                cpuMemory.showStage(id, Stage.BEFORE);
                scrollToSection(cpuMemory);
                cpuMemory.nextMicroStep();
            } else {
                scrollToSection(flow);
            }
        }
    }

    private void previousCheckpoint() {
        stopForNavigation();
        PlaybackController playback = app.playback();
        String id = playback.snapshot().runningProcessId();
        if (isCpuFocused() && id != null) {
            Stage current = inspectedStage(id);
            if (current.ordinal() > Stage.FETCH.ordinal()) {
                cpuMemory.showStage(id, Stage.values()[current.ordinal() - 1]);
                return;
            }
            if (current == Stage.BEFORE || playback.time() == 0 || !flow.flowModel().transfers().isEmpty()) {
                cpuMemory.showStage(id, Stage.BEFORE);
                scrollToSection(flow);
                return;
            }
        }
        if (playback.stepBack()) {
            String previousCpu = playback.snapshot().runningProcessId();
            if (previousCpu == null) {
                scrollToSection(flow);
            } else {
                cpuMemory.showStage(previousCpu, Stage.WRITE_BACK);
                scrollToSection(cpuMemory);
            }
        }
    }

    private void stopForNavigation() {
        stopWatch();
        app.playback().pause();
        flow.stopAnimation();
        cpuMemory.stopCycle();
        setJourney("");
    }

    private Stage inspectedStage(String id) {
        var lesson = cpuMemory.lessonSnapshot();
        return id != null && lesson != null && lesson.selected() != null && id.equals(lesson.selected().processId())
                ? lesson.stage() : Stage.BEFORE;
    }

    private boolean isCpuFocused() {
        return focusedSection == cpuMemory;
    }
    public void stepScheduler() { stopWatch(); app.playback().step(); }
    public void resetPlayback() {
        stopWatch();
        if (!app.playback().canReset()) { return; }
        flow.settleNextUpdate();
        app.playback().reset();
        scrollToSection(flow);
    }
    public void skipToEnd() {
        stopWatch();
        if (!app.playback().canSkipToEnd()) { return; }
        flow.settleNextUpdate();
        app.playback().skipToEnd();
    }
    public void refresh() {
        AlgorithmType selected = selectedAlgorithm();
        boolean roundRobin = selected == AlgorithmType.RR;
        algorithm.setToolTipText(selected.displayName());
        algorithm.getAccessibleContext().setAccessibleDescription(selected.displayName());
        quantum.setValue(app.editor().quantum()); quantum.setEnabled(roundRobin);
        quantum.setVisible(roundRobin); quantumLabel.setVisible(roundRobin);
        run.setEnabled(!frame.isBusy() && !app.editor().processes().isEmpty());
        save.setEnabled(!app.isHistoryBusy() && app.historySavingEnabled() && app.simulation().isPresent());
        boolean needsRun = app.isSimulationStale(selectedAlgorithm());
        stale.setVisible(needsRun);
        stale.setText(needsRun ? "Settings changed. Open Setup and rerun to update the results." : "");
        SimulationResult r = app.simulation().orElse(null);
        if (r == null) {
            showing.setText(app.editor().processes().isEmpty() ? "Load an example or add processes to start."
                    : "Ready to run · " + app.editor().name());
        } else {
            showing.setText("Showing: " + r.algorithm().showingLabel(r.quantum()) + " - " + r.scenario().name());
            if (displayed != r) {
                stopWatch();
                focusedSection = flow;
                watchedProcess.removeAllItems();
                for (var spec : r.scenario().processes()) { watchedProcess.addItem(spec.id()); }
                setSetupOpen(false);
                setMoreOpen(false);
                setJourney("");
                displayed = r; metrics.setResult(r); slices.setResult(r); events.setResult(r); gantt.setResult(r, true); gantt.fit();
                SummaryMetrics s = r.summary();
                summary.setText("<html>Avg. waiting " + Formats.decimal2(s.averageWaiting()) + " | Avg. turnaround "
                        + Formats.decimal2(s.averageTurnaround()) + " | Avg. response " + Formats.decimal2(s.averageResponse())
                        + " | CPU utilization " + Formats.percent2(s.cpuUtilizationPercent()) + " | Throughput "
                        + Formats.decimal3(s.throughput()) + " | Makespan " + s.makespan() + "<br>Utilization and throughput use the window 0 to "
                        + s.makespan() + ", including idle time.</html>");
                summary.setToolTipText("<html>Turnaround = completion - arrival; waiting = turnaround - burst; response = first start - arrival.<br>"
                        + "Averages divide the total by process count. CPU utilization = 100 × busy time / makespan.<br>"
                        + "Throughput = process count / makespan. Makespan is the last completion time.</html>");
            }
        }
        showing.setToolTipText(showing.getText());
        playbackChanged();
    }
    private void playbackChanged() {
        PlaybackController p = app.playback();
        step.setEnabled(p.canStep()); reset.setEnabled(p.canReset()); end.setEnabled(p.canSkipToEnd());
        refreshWatchButtons();
        boolean hasResult = p.result().isPresent();
        watchedProcess.setEnabled(hasResult);
        playbackControls.setVisible(hasResult);
        sectionLinks.setVisible(hasResult);
        cpuMemory.getParent().setVisible(hasResult);
        timelineResults.getParent().setVisible(hasResult);
        if (!hasResult) {
            completed = false;
            setSetupOpen(true);
            stopWatch();
            setJourney("");
            flow.clear();
            cpuMemory.clear();
            return;
        }
        TimelineSnapshot s = p.snapshot(); SimulationResult r = p.result().orElseThrow();
        boolean reachedEnd = s.finished() && !completed;
        if (completed && !s.finished()) { setJourney(""); }
        completed = s.finished();
        if (reachedEnd) { flow.settleNextUpdate(); }
        flow.setSnapshot(r, s, p.state(), p.speed().delayMs());
        cpuMemory.setSnapshot(r, s, p.state());
        clock.setText("Time: " + s.time() + " / " + s.makespan());
        cpu.setText("CPU: " + (s.finished() ? "Finished" : s.idle() ? "Idle" : "Running " + s.runningProcessId()));
        queueHeading.setText(r.algorithm() == AlgorithmType.SJF ? "Ready processes (next pick first)" : "Ready queue (front -> back)");
        queue.setQueue(s.readyQueue()); states.setSnapshot(r, s); gantt.setTime(s.time());
        if (displayed == r) {
            events.setVisibleCount(s.visibleEventCount()); eventTable.repaint();
            if (events.getRowCount() > 0) { eventTable.scrollRectToVisible(eventTable.getCellRect(events.getRowCount() - 1, 0, true)); }
        }
        if (reachedEnd) {
            String followed = watchMode == WatchMode.PROCESS ? (String) watchedProcess.getSelectedItem() : null;
            stopTimer();
            scrollToSection(flow);
            flow.highlightFollowedProcess(followed);
            String completion = (followed == null ? "All processes" : followed) + " completed at t=" + s.time() + ".";
            var processes = r.scenario().processes();
            if (processes.size() == 1 && processes.get(0).arithmetic() != null) {
                completion += " Result " + processes.get(0).arithmetic().result() + " stored in RAM X.";
            }
            setJourney(completion);
        }
    }
    private void toggleWatch(WatchMode mode) {
        if (watchMode != WatchMode.NONE) {
            boolean sameMode = watchMode == mode;
            stopWatch();
            if (sameMode) { return; }
        }
        PlaybackController playback = app.playback();
        if (playback.canPause()) { playback.pause(); }
        watchMode = mode;
        demonstrated.clear();
        flow.highlightFollowedProcess(mode == WatchMode.PROCESS ? (String) watchedProcess.getSelectedItem() : null);
        refreshWatchButtons();
        String id = playback.snapshot().runningProcessId();
        if (mode == WatchMode.ALL && id != null && isCpuFocused()) {
            showWatchInstruction(id, true);
        } else {
            replayWatchFlow(mode == WatchMode.ALL);
        }
    }

    private void continueWatch() {
        if (watchMode == WatchMode.NONE) { return; }
        PlaybackController playback = app.playback();
        TimelineSnapshot snapshot = playback.snapshot();
        String id = snapshot.runningProcessId();
        if (watchMode != WatchMode.PROCESS) {
            if (watchMode == WatchMode.HIGHLIGHTS && (id == null || demonstrated.contains(id))) {
                jumpToHighlight(playback, snapshot);
            } else if (id == null) {
                var nextEvent = playback.result().orElseThrow().events().get(snapshot.visibleEventCount());
                jumpWatch(playback, nextEvent.time(), "CPU idle");
            } else {
                showWatchInstruction(id);
            }
            return;
        }
        id = (String) watchedProcess.getSelectedItem();
        String selectedId = id;
        var process = snapshot.processes().stream().filter(row -> row.processId().equals(selectedId)).findFirst().orElseThrow();
        if (process.state() == ProcessState.COMPLETED) {
            stopWatch();
            scrollToSection(flow);
            flow.highlightFollowedProcess(id);
            setJourney(id + " completed at t=" + snapshot.time() + ".");
        } else if (id.equals(snapshot.runningProcessId())) {
            showWatchInstruction(id);
        } else {
            advanceWatch();
        }
    }

    private void jumpToHighlight(PlaybackController playback, TimelineSnapshot snapshot) {
        SimulationResult result = playback.result().orElseThrow();
        int target = result.slices().stream()
                .filter(slice -> slice.kind() == SliceKind.PROCESS && slice.start() > snapshot.time()
                        && !demonstrated.contains(slice.processId()))
                .findFirst().map(ExecutionSlice::start).orElse(result.makespan());
        jumpWatch(playback, target, "Highlights");
    }

    private void jumpWatch(PlaybackController playback, int target, String reason) {
        int from = playback.time();
        if (!playback.advanceTo(target)) { stopWatch(); return; }
        if (watchMode == WatchMode.NONE) { return; }
        setJourney(reason + " · jumped from t=" + from + " to t=" + target);
        replayWatchFlow();
    }

    private void showWatchInstruction(String id) {
        showWatchInstruction(id, false);
    }

    private void showWatchInstruction(String id, boolean resume) {
        setJourney("");
        watchingInstruction = true;
        scrollToSection(cpuMemory);
        cpuMemory.playGuidedCycle(id, app.playback().speed().delayMs(),
                watchMode == WatchMode.HIGHLIGHTS, resume, () -> {
                    if (watchMode == WatchMode.HIGHLIGHTS) { demonstrated.add(id); }
                    advanceWatch();
                });
    }

    private void advanceWatch() {
        if (watchMode == WatchMode.NONE) { return; }
        PlaybackController playback = app.playback();
        TimelineSnapshot previous = playback.snapshot();
        boolean inCpu = watchingInstruction;
        String id = (String) watchedProcess.getSelectedItem();
        if (!playback.step()) { stopWatch(); return; }
        if (watchMode == WatchMode.NONE) { return; }
        TimelineSnapshot snapshot = playback.snapshot();
        if (watchMode != WatchMode.PROCESS) {
            if (inCpu && Objects.equals(previous.runningProcessId(), snapshot.runningProcessId())
                    && flow.flowModel().transfers().isEmpty()) {
                continueWatch();
            } else {
                setJourney("");
                replayWatchFlow();
            }
            return;
        }
        if (id.equals(snapshot.runningProcessId()) && inCpu) {
            continueWatch();
        } else {
            String state = snapshot.processes().stream().filter(row -> row.processId().equals(id))
                    .findFirst().orElseThrow().state().label();
            setJourney(id + " · " + state + " at t=" + snapshot.time());
            replayWatchFlow();
        }
    }

    private void replayWatchFlow() {
        replayWatchFlow(false);
    }

    private void replayWatchFlow(boolean resume) {
        watchingInstruction = false;
        scrollToSection(flow);
        watchDelay.setInitialDelay(flow.replayGuidedTransfers(resume));
        watchDelay.restart();
    }

    private void scrollToSection(Component content) {
        focusedSection = content;
        int maxY = Math.max(0, page.getHeight() - pageScroll.getViewport().getHeight());
        pageScroll.getViewport().setViewPosition(new Point(0, Math.min(maxY, content.getParent().getY())));
        refreshWatchButtons();
    }

    private void stopWatch() {
        stopWatch(false);
    }

    private void stopWatch(boolean preserveFrame) {
        if (watchMode == WatchMode.NONE) { return; }
        watchMode = WatchMode.NONE;
        watchingInstruction = false;
        watchDelay.stop();
        cpuMemory.stopCycle();
        if (preserveFrame) { flow.pauseGuidedReplay(); } else { flow.stopAnimation(); }
        flow.highlightFollowedProcess(null);
        refreshWatchButtons();
        setJourney("Follow paused.");
    }

    private void refreshWatchButtons() {
        PlaybackController playback = app.playback();
        boolean available = playback.canStep() || playback.canPause();
        boolean guided = watchMode != WatchMode.NONE;
        play.setEnabled(!guided && playback.canStep());
        pause.setEnabled(guided || playback.canPause());
        next.setEnabled(available);
        previous.setEnabled(playback.result().isPresent() && (playback.time() > 0 || isCpuFocused()));
        playSchedule.setEnabled(available);
        playSchedule.setText(playback.canPause() ? "Pause Schedule" : "Play Schedule");
        watch.setEnabled(watchMode == WatchMode.PROCESS || available && watchedProcess.getItemCount() > 0);
        watchHighlights.setEnabled(watchMode == WatchMode.HIGHLIGHTS || available);
        watch.setText(watchMode == WatchMode.PROCESS ? "Pause Follow" : "Watch Process");
        watchHighlights.setText(watchMode == WatchMode.HIGHLIGHTS ? "Pause Highlights" : "Watch Highlights");
    }

    public void stopTimer() { stopWatch(); timer.stop(); flow.stopAnimation(); cpuMemory.stopCycle(); }
}
