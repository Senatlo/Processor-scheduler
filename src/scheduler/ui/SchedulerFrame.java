package scheduler.ui;

import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GraphicsEnvironment;
import java.awt.Rectangle;
import java.awt.event.MouseAdapter;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.function.Consumer;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JFileChooser;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JMenu;
import javax.swing.JMenuBar;
import javax.swing.JMenuItem;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.KeyStroke;
import javax.swing.filechooser.FileNameExtensionFilter;
import scheduler.controller.AppController;
import scheduler.model.AlgorithmType;
import scheduler.model.ArithmeticLesson;
import scheduler.model.ExampleWorkloads;
import scheduler.model.Formats;
import scheduler.model.Limits;
import scheduler.model.ProcessSpec;
import scheduler.model.Scenario;
import scheduler.model.SimulationResult;
import scheduler.storage.AppLog;
import scheduler.storage.DataDirectory;
import scheduler.storage.HistoryEntry;

/** Main desktop shell, asynchronous use-case wiring and unsaved-work protection. */
public final class SchedulerFrame extends JFrame {
    private final AppController app;
    private final DataDirectory data;
    private final AppLog log;
    private static final String[] SECTIONS = {"Processes", "Simulator", "Compare", "History", "Help", "Arithmetic lesson"};
    private final CardLayout toolLayout = new CardLayout();
    private final JPanel tools = new JPanel(toolLayout);
    private final JPanel drawer = new JPanel(new BorderLayout());
    private final JLabel toolTitle = new JLabel();
    private int activeSection = 1;
    private final JLabel status = new JLabel("Ready.");
    private final JLabel workload = new JLabel();
    private final JPanel busyPane = new JPanel();
    private final SimulatorPanel simulator;
    private final ProcessManagerPanel processManager;
    private final ComparisonPanel comparison;
    private final ReportsPanel reports;
    private final HelpPanel help;
    private final ArithmeticPanel arithmetic;
    private JMenuItem runItem, playItem, stepItem, resetItem, endItem, compareItem, historyItem;
    private JMenuItem exportResultsItem, exportEventsItem, exportComparisonItem;
    private boolean busy;
    private boolean writing;
    public SchedulerFrame(AppController app, DataDirectory data, AppLog log) {
        super("CPU Scheduling Simulator"); this.app = app; this.data = data; this.log = log;
        setDefaultCloseOperation(DO_NOTHING_ON_CLOSE); setLayout(new BorderLayout());
        processManager = new ProcessManagerPanel(app.editor(), this::newScenario);
        simulator = new SimulatorPanel(app, this);
        comparison = new ComparisonPanel(app, this);
        reports = new ReportsPanel(app, this, data);
        help = new HelpPanel(this::loadExample);
        arithmetic = new ArithmeticPanel(this::runArithmeticLesson);
        add(masthead(), BorderLayout.NORTH);
        JPanel workspace = new JPanel(new BorderLayout());
        workspace.add(simulator, BorderLayout.CENTER);
        for (int index : new int[]{0, 2, 3, 4, 5}) { tools.add(section(index), SECTIONS[index]); }
        JPanel drawerHeader = new JPanel(new BorderLayout());
        drawerHeader.setBackground(Palette.ACCENT_TINT);
        drawerHeader.setBorder(BorderFactory.createEmptyBorder(6, 14, 6, 12));
        toolTitle.setFont(toolTitle.getFont().deriveFont(Font.BOLD, 17f));
        drawerHeader.add(toolTitle, BorderLayout.CENTER);
        JButton closeTools = new JButton("Close Tools");
        closeTools.addActionListener(event -> showTab(1));
        drawerHeader.add(closeTools, BorderLayout.EAST);
        drawer.add(drawerHeader, BorderLayout.NORTH);
        drawer.add(tools, BorderLayout.CENTER);
        drawer.setPreferredSize(new Dimension(0, 315));
        drawer.setVisible(false);
        workspace.add(drawer, BorderLayout.SOUTH);
        add(workspace, BorderLayout.CENTER);
        status.setForeground(Palette.FLOW_MUTED);
        status.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, Palette.FLOW_BORDER),
                BorderFactory.createEmptyBorder(5, 14, 5, 14)));
        add(status, BorderLayout.SOUTH);
        setJMenuBar(menus());
        busyPane.setOpaque(false); busyPane.setFocusable(true); busyPane.addMouseListener(new MouseAdapter() { });
        busyPane.setCursor(Cursor.getPredefinedCursor(Cursor.WAIT_CURSOR)); setGlassPane(busyPane);
        Rectangle screen = GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds();
        setSize(Math.min(1280, screen.width), Math.min(800, screen.height));
        setMinimumSize(new Dimension(Math.min(1024, screen.width), Math.min(700, screen.height))); setLocationRelativeTo(null);
        addWindowListener(new WindowAdapter() { @Override public void windowClosing(WindowEvent e) { exit(); } });
        app.addChangeListener(this::refresh); app.playback().addChangeListener(this::refreshMenus); refresh();
    }

    private JPanel masthead() {
        JPanel bar = new JPanel(new BorderLayout(16, 0));
        bar.setBackground(Palette.MASTHEAD);
        bar.setBorder(BorderFactory.createEmptyBorder(5, 16, 5, 16));
        JLabel title = new JLabel("CPU Scheduling Simulator");
        title.setForeground(java.awt.Color.WHITE);
        title.setFont(title.getFont().deriveFont(Font.BOLD, 18f));
        workload.setForeground(Palette.ACCENT_TINT);
        bar.add(title, BorderLayout.WEST);
        bar.add(workload, BorderLayout.EAST);
        return bar;
    }
    public boolean isBusy() { return busy; }
    public boolean flushEditor() {
        if (!processManager.flushName()) { return false; }
        return activeSection == 2 ? comparison.flushQuantum() : simulator.flushQuantum();
    }
    boolean flushSimulationEditor() { return processManager.flushName() && simulator.flushQuantum(); }
    public void status(String message) { status.setText(message); }
    public void showTab(int index) {
        activeSection = index;
        drawer.setVisible(index != 1);
        if (index != 1) {
            toolLayout.show(tools, SECTIONS[index]);
            toolTitle.setText(SECTIONS[index]);
            drawer.setPreferredSize(new Dimension(0, index == 2 ? 375 : 315));
        }
        revalidate();
        repaint();
        refreshMenus();
    }

    JPanel section(int index) {
        return switch (index) {
            case 0 -> processManager;
            case 1 -> simulator;
            case 2 -> comparison;
            case 3 -> reports;
            case 4 -> help;
            case 5 -> arithmetic;
            default -> throw new IllegalArgumentException("Unknown workspace section");
        };
    }

    JPanel workspaceToolbar(Component setup) {
        JPanel bar = new JPanel(new BorderLayout(8, 0));
        bar.setBackground(Palette.FLOW_SURFACE);
        bar.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, Palette.FLOW_BORDER),
                BorderFactory.createEmptyBorder(4, 6, 4, 6)));
        JPanel guide = new JPanel(new FlowLayout(FlowLayout.LEADING, 6, 4));
        guide.setOpaque(false);
        List<ExampleWorkloads.Example> examples = ExampleWorkloads.all();
        JComboBox<String> picker = new JComboBox<>(examples.stream().map(ExampleWorkloads.Example::name)
                .toArray(String[]::new));
        JLabel exampleLabel = new JLabel("Example");
        exampleLabel.setLabelFor(picker);
        exampleLabel.setForeground(Palette.FLOW_MUTED);
        guide.add(exampleLabel);
        guide.add(picker);
        JButton load = new JButton("Load Example");
        load.addActionListener(event -> loadExample(examples.get(picker.getSelectedIndex())));
        guide.add(load);
        bar.add(guide, BorderLayout.WEST);
        bar.add(setup, BorderLayout.CENTER);
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.TRAILING, 6, 4));
        actions.setOpaque(false);
        JButton processes = new JButton("Processes");
        processes.addActionListener(event -> showTab(activeSection == 0 ? 1 : 0));
        actions.add(processes);
        JButton toolsButton = new JButton("Tools");
        toolsButton.getAccessibleContext().setAccessibleDescription("Open Compare, History, Help, or Arithmetic lesson");
        JPopupMenu toolMenu = new JPopupMenu();
        for (int index : new int[]{2, 3, 4, 5}) {
            JMenuItem tool = new JMenuItem(SECTIONS[index]);
            tool.addActionListener(event -> showTab(index));
            toolMenu.add(tool);
        }
        toolsButton.addActionListener(event -> toolMenu.show(toolsButton, 0, toolsButton.getHeight()));
        actions.add(toolsButton);
        bar.add(actions, BorderLayout.EAST);
        return bar;
    }
    /** Runs one use case at a time so saved snapshots cannot be edited before their apply step. */
    public <T> void task(Callable<T> compute, Consumer<T> apply, String title, boolean write, boolean history) {
        if (busy || (history && app.isHistoryBusy())) { return; }
        busy = true; writing = write; if (history) { app.setHistoryBusy(true); }
        enableTree(processManager, false);
        busyPane.setVisible(true); busyPane.requestFocusInWindow(); setCursor(Cursor.getPredefinedCursor(Cursor.WAIT_CURSOR)); refresh();
        BackgroundTask.run(compute, value -> {
            finish(history); apply.accept(value); refresh();
        }, failure -> {
            finish(history);
            BackgroundTask.run(() -> {
                if (failure instanceof scheduler.storage.ScenarioFormatException e) {
                    log.error("ui", title + " failed: " + e.errors().size() + " validation errors");
                } else { log.error("ui", title + " failed", failure); }
                return Boolean.TRUE;
            }, ignored -> { },
                    ignored -> System.err.println("Error log could not be written."));
            Dialogs.failure(this, title, failure); status("Warning: " + title + ". " + failure.getMessage());
            if (history && write) { refreshHistory(); }
        });
    }
    private void finish(boolean history) {
        busy = false; writing = false; busyPane.setVisible(false); setCursor(Cursor.getDefaultCursor());
        enableTree(processManager, true); processManager.refresh();
        if (history) { app.setHistoryBusy(false); } refresh();
    }
    private void refresh() {
        setTitle("CPU Scheduling Simulator - " + app.editor().name() + (app.editor().isDirty() ? "*" : ""));
        int count = app.editor().processes().size();
        workload.setText(app.editor().name() + "   ·   " + count + (count == 1 ? " process" : " processes"));
        workload.setToolTipText(workload.getText());
        if (simulator != null) { simulator.refresh(); } if (comparison != null) { comparison.refresh(); }
        if (reports != null) { reports.refresh(); } refreshMenus();
        if (busy) { enableTree(processManager, false); }
    }
    private static void enableTree(java.awt.Component component, boolean enabled) {
        component.setEnabled(enabled);
        if (component instanceof java.awt.Container container) {
            for (java.awt.Component child : container.getComponents()) { enableTree(child, enabled); }
        }
    }
    private void refreshMenus() {
        if (runItem == null) { return; }
        runItem.setEnabled(!busy && !app.editor().processes().isEmpty()); compareItem.setEnabled(runItem.isEnabled());
        var p = app.playback(); playItem.setEnabled(!busy && (p.canPlay() || p.canPause()));
        stepItem.setEnabled(!busy && p.canStep()); resetItem.setEnabled(!busy && p.canReset()); endItem.setEnabled(!busy && p.canSkipToEnd());
        historyItem.setEnabled(!busy && !app.isHistoryBusy() && app.historySavingEnabled()
                && (activeSection == 2 ? app.comparison().isPresent() : app.simulation().isPresent()));
        exportResultsItem.setEnabled(!busy && app.simulation().isPresent()); exportEventsItem.setEnabled(exportResultsItem.isEnabled());
        exportComparisonItem.setEnabled(!busy && app.comparison().isPresent());
    }
    public void refreshHistory() {
        task(app::loadHistory, loaded -> { app.acceptHistory(loaded); warnings("History refreshed."); }, "History Problem", false, true);
    }
    private void warnings(String success) {
        status(app.warnings().isEmpty() ? success : "Warning: " + String.join(" ", app.warnings()));
    }
    public void saveSimulationHistory() {
        if (app.simulation().isEmpty() || !app.historySavingEnabled()) { return; }
        SimulationResult result = app.simulation().orElseThrow();
        task(() -> app.saveToHistory(result), e -> { app.acceptHistoryEntry(e); status("Run saved to history."); }, "History Problem", true, true);
    }
    public void saveComparisonHistory() {
        if (app.comparison().isEmpty() || !app.historySavingEnabled()) { return; }
        var result = app.comparison().orElseThrow();
        task(() -> app.saveToHistory(result), e -> { app.acceptHistoryEntry(e); status("Comparison saved to history."); }, "History Problem", true, true);
    }
    public void openHistory(HistoryEntry entry) {
        continueAfterSave(() -> task(() -> app.reopen(entry), reopened -> {
            app.acceptReopened(reopened);
            processManager.resetForm();
            if (reopened.simulation() != null) { simulator.selectAlgorithm(reopened.simulation().algorithm()); }
            showTab(reopened.simulation() == null ? 2 : 1); warnings("History entry reopened and recalculated.");
        }, "History Problem", false, true));
    }
    public void deleteHistory(HistoryEntry entry) {
        if (!Dialogs.confirm(this, "Delete the history entry saved at " + Formats.timestamp(entry.savedAt()) + "? This cannot be undone.")) { return; }
        task(() -> { app.deleteHistoryEntry(entry); return entry; }, e -> {
            app.acceptDeletedHistoryEntry(e); status("History entry deleted.");
        }, "History Problem", true, true);
    }
    private void newScenario() {
        if (busy) { return; }
        if (!app.editor().isDirty() && !app.editor().processes().isEmpty()
                && !Dialogs.confirm(this, "Remove all " + app.editor().processes().size() + " processes and start a new scenario?")) { return; }
        continueAfterSave(() -> {
            app.editor().reset();
            processManager.resetForm();
            status("New scenario.");
            showTab(0);
        });
    }
    private void loadExample(ExampleWorkloads.Example example) {
        continueAfterSave(() -> {
            app.editor().replaceWith(example.scenario(), null);
            processManager.resetForm();
            showTab(1);
            status("Loaded '" + example.name() + "'. Start with Run Simulation.");
        });
    }
    private void runArithmeticLesson(ArithmeticLesson lesson) {
        continueAfterSave(() -> {
            ProcessSpec process = new ProcessSpec("P1", 0, ArithmeticLesson.BURST, lesson);
            app.editor().startDraft(new Scenario("Arithmetic lesson", List.of(process), Limits.DEFAULT_QUANTUM));
            processManager.resetForm();
            simulator.selectAlgorithm(AlgorithmType.FCFS);
            simulator.runSimulation();
        });
    }
    private void continueAfterSave(Runnable continuation) {
        if (busy || !flushEditor()) { return; }
        if (!app.editor().isDirty()) { continuation.run(); return; }
        int answer = Dialogs.unsaved(this, app.editor().name());
        if (answer == 0) { saveScenario(false, continuation); } else if (answer == 1) { continuation.run(); }
    }
    private void openScenario() {
        continueAfterSave(() -> choose(data.scenarios(), null, "csv", false, path ->
            task(() -> app.loadScenario(path), loaded -> {
                app.acceptLoadedScenario(loaded, path);
                processManager.resetForm();
                showTab(0);
                warnings("Loaded '" + loaded.scenario().name() + "' (" + loaded.scenario().processes().size() + " processes) from " + path);
            }, "Cannot Open Scenario", false, false)));
    }
    private void saveScenario(boolean saveAs, Runnable continuation) {
        if (busy || !flushEditor()) { return; } Scenario snapshot = app.editor().snapshot();
        Consumer<Path> save = path -> task(() -> { app.saveScenario(snapshot, path); return path; }, saved -> {
            app.acceptSaved(saved); status("Scenario saved to " + saved); if (continuation != null) { continuation.run(); }
        }, "Cannot Save", true, false);
        if (!saveAs && app.editor().file().isPresent()) { save.accept(app.editor().file().orElseThrow()); }
        else { choose(data.scenarios(), safe(snapshot.name()) + ".csv", "csv", true, save); }
    }
    public void exportResults() {
        app.simulation().ifPresent(r -> choose(data.exports(), safe(r.scenario().name()) + "-" + r.algorithm().code() + "-results.csv", "csv", true,
            path -> task(() -> { app.exportResults(r, path); return path; }, p -> status("Results exported to " + p), "Cannot Export", true, false)));
    }
    public void exportEvents() {
        app.simulation().ifPresent(r -> choose(data.exports(), safe(r.scenario().name()) + "-" + r.algorithm().code() + "-events.txt", "txt", true,
            path -> task(() -> { app.exportEventLog(r, path); return path; }, p -> status("Event log exported to " + p), "Cannot Export", true, false)));
    }
    public void exportComparison() {
        app.comparison().ifPresent(c -> choose(data.exports(), safe(c.scenario().name()) + "-comparison.csv", "csv", true,
            path -> task(() -> { app.exportComparison(c, path); return path; }, p -> status("Comparison exported to " + p), "Cannot Export", true, false)));
    }
    private static String safe(String name) { return name.replaceAll("[^A-Za-z0-9 _-]", "_"); }
    private void choose(Path directory, String filename, String extension, boolean save, Consumer<Path> selected) {
        if (busy) { return; }
        task(() -> data.ensure(directory), folder -> {
            JFileChooser chooser = new JFileChooser(folder.toFile()); chooser.setFileFilter(new FileNameExtensionFilter(extension.toUpperCase(java.util.Locale.ROOT) + " files", extension));
            if (filename != null) { chooser.setSelectedFile(folder.resolve(filename).toFile()); }
            int answer = save ? chooser.showSaveDialog(this) : chooser.showOpenDialog(this);
            if (answer != JFileChooser.APPROVE_OPTION) { return; }
            Path path = chooser.getSelectedFile().toPath();
            if (save && !path.getFileName().toString().toLowerCase(java.util.Locale.ROOT).endsWith("." + extension)) {
                path = path.resolveSibling(path.getFileName() + "." + extension);
            }
            Path destination = path;
            if (save) {
                task(() -> destination.toFile().exists(), exists -> {
                    if (!exists || Dialogs.confirm(this, "\"" + destination + "\" already exists. Replace it?")) { selected.accept(destination); }
                }, "Cannot Save", false, false);
            } else { selected.accept(destination); }
        }, save ? "Cannot Save" : "Cannot Open Scenario", false, false);
    }
    private void exit() {
        if (writing) { status("Please wait: a file is being saved."); return; }
        if (busy) { status("Please wait for the current operation to finish."); return; }
        continueAfterSave(() -> task(() -> { log.info("application", "Exit"); return Boolean.TRUE; }, ignored -> {
            simulator.stopTimer(); dispose();
        }, "Cannot Exit", true, false));
    }
    private JMenuBar menus() {
        JMenuBar bar = new JMenuBar(); JMenu file = menu(bar, "File", 'F');
        item(file, "New Scenario", "control N", this::newScenario); item(file, "Open Scenario...", "control O", this::openScenario);
        item(file, "Save Scenario", "control S", () -> saveScenario(false, null));
        item(file, "Save Scenario As...", "control shift S", () -> saveScenario(true, null)); file.addSeparator();
        exportResultsItem = item(file, "Export Results CSV...", null, this::exportResults);
        exportEventsItem = item(file, "Export Event Log...", null, this::exportEvents);
        exportComparisonItem = item(file, "Export Comparison CSV...", null, this::exportComparison); file.addSeparator();
        item(file, "Exit", "control Q", this::exit);
        JMenu view = menu(bar, "View", 'V');
        for (int i = 0; i < SECTIONS.length; i++) { int index = i; item(view, SECTIONS[i], "control " + (i + 1), () -> showTab(index)); }
        JMenu sim = menu(bar, "Simulation", 'S');
        runItem = item(sim, "Run Simulation", "control R", simulator::runSimulation);
        playItem = item(sim, "Play / Pause", "control P", simulator::togglePlay);
        stepItem = item(sim, "Step", "control T", simulator::stepScheduler);
        resetItem = item(sim, "Reset Playback", "control shift R", simulator::resetPlayback);
        endItem = item(sim, "Skip to End", "control E", simulator::skipToEnd); sim.addSeparator();
        compareItem = item(sim, "Compare All Algorithms", "control M", comparison::compareAll); sim.addSeparator();
        historyItem = item(sim, "Save to History", null, () -> { if (activeSection == 2) { saveComparisonHistory(); } else { saveSimulationHistory(); } });
        JMenu examples = menu(bar, "Examples", 'E');
        for (var example : ExampleWorkloads.all()) { item(examples, example.name(), null, () -> loadExample(example)); }
        JMenu helpMenu = menu(bar, "Help", 'H');
        item(helpMenu, "User Guide", "F1", () -> { showTab(4); help.selectTopic(0); });
        item(helpMenu, "Keyboard Shortcuts", null, () -> { showTab(4); help.selectTopic(7); });
        item(helpMenu, "About", null, () -> JOptionPane.showMessageDialog(this,
                "CPU Scheduling Simulator 1.0.0\nAl-Quds University\nAdham SalahAldein and Osama Banat\n"
                + "Built with the Java SE standard library (Swing); data stored in local CSV/text files\nJava "
                + System.getProperty("java.version"), "About", JOptionPane.INFORMATION_MESSAGE));
        return bar;
    }
    private static JMenu menu(JMenuBar bar, String text, char mnemonic) {
        JMenu menu = new JMenu(text); menu.setMnemonic(mnemonic); bar.add(menu); return menu;
    }
    private JMenuItem item(JMenu menu, String text, String shortcut, Runnable action) {
        JMenuItem item = new JMenuItem(text); if (shortcut != null) { item.setAccelerator(KeyStroke.getKeyStroke(shortcut)); }
        item.addActionListener(e -> action.run()); menu.add(item); return item;
    }
}
