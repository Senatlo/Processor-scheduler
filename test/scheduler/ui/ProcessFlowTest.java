package scheduler.ui;

import java.awt.Component;
import java.awt.Container;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.util.List;
import javax.swing.SwingUtilities;
import scheduler.controller.PlaybackController;
import scheduler.controller.PlaybackState;
import scheduler.engine.Fixtures;
import scheduler.engine.SchedulerEngine;
import scheduler.engine.SnapshotCalculator;
import scheduler.model.AlgorithmType;
import scheduler.model.EventType;
import scheduler.model.ExampleWorkloads;
import scheduler.model.ProcessStatus;
import scheduler.model.SimulationResult;
import scheduler.testing.Check;
import scheduler.testing.TestSuite;
import scheduler.ui.ProcessFlowModel.Station;

/** Literal F-01/F-02 flow expectations and deterministic presentation-only motion checks (QA-02 section 5.6). */
public final class ProcessFlowTest implements TestSuite {
    @Override public String name() { return "ProcessFlowTest"; }

    @Override public List<Test> tests() {
        return List.of(
                new Test("UNIT flow F-01 station contents at zero and RR boundary two", ProcessFlowTest::stations),
                new Test("UNIT flow transfers preserve arrival requeue dispatch order", ProcessFlowTest::transfers),
                new Test("UNIT flow completed processes follow literal finish order", ProcessFlowTest::completed),
                new Test("UNIT flow idle and non-RR routes do not invent process transfers", ProcessFlowTest::idle),
                new Test("UNIT flow animation toggle reset and skip settle without changing data", () ->
                        SwingUtilities.invokeAndWait(ProcessFlowTest::settlement)),
                new Test("UNIT flow automatic replay freezes on pause and resumes without advancing clock", () ->
                        SwingUtilities.invokeAndWait(ProcessFlowTest::pause)),
                new Test("UNIT flow gives each boundary transfer time to finish", () ->
                        SwingUtilities.invokeAndWait(ProcessFlowTest::pacing)),
                new Test("UNIT flow paints narrow wide and dense states with accessible full contents", () ->
                        SwingUtilities.invokeAndWait(ProcessFlowTest::render)));
    }

    private static SimulationResult result() { return new SchedulerEngine().simulate(Fixtures.f01(2), AlgorithmType.RR); }
    private static ProcessFlowModel at(SimulationResult result, int time) {
        return ProcessFlowModel.from(result, SnapshotCalculator.at(result, time));
    }
    private static List<String> ids(List<ProcessStatus> processes) {
        return processes.stream().map(ProcessStatus::processId).toList();
    }

    private static void stations() {
        SimulationResult result = result();
        ProcessFlowModel zero = at(result, 0);
        Check.equal(List.of("P2", "P3"), ids(zero.arrivals()), "not arrived");
        Check.equal(List.of(), ids(zero.ready()), "empty queue");
        Check.equal(List.of("P1"), ids(zero.cpu()), "CPU");
        Check.equal(6, zero.cpu().get(0).remaining(), "remaining at zero");
        Check.equal(List.of(), ids(zero.completed()), "no completion");
        ProcessFlowModel two = at(result, 2);
        Check.equal(List.of(), ids(two.arrivals()), "all arrived");
        Check.equal(List.of("P3", "P1"), ids(two.ready()), "RR boundary queue");
        Check.equal(List.of("P2"), ids(two.cpu()), "CPU at two");
        Check.equal(3, two.cpu().get(0).remaining(), "P2 remaining");
        Check.equal("Running", two.cpuLabel(), "CPU status");
        Check.unmodifiable(two.ready(), "station immutability");
        Check.unmodifiable(two.transfers(), "transfer immutability");
    }

    private static void transfers() {
        ProcessFlowModel two = at(result(), 2);
        Check.equal(List.of("P3", "P1", "P2"),
                two.transfers().stream().map(ProcessFlowModel.Transfer::processId).toList(), "event process order");
        Check.equal(List.of(EventType.ARRIVAL, EventType.REQUEUE, EventType.DISPATCH),
                two.transfers().stream().map(ProcessFlowModel.Transfer::eventType).toList(), "event types");
        Check.equal(List.of(Station.ARRIVALS, Station.CPU, Station.READY),
                two.transfers().stream().map(ProcessFlowModel.Transfer::from).toList(), "sources");
        Check.equal(List.of(Station.READY, Station.READY, Station.CPU),
                two.transfers().stream().map(ProcessFlowModel.Transfer::to).toList(), "destinations");
        Check.equal(List.of(EventType.ARRIVAL), at(result(), 1).transfers().stream()
                .map(ProcessFlowModel.Transfer::eventType).toList(), "no invented dispatch during continued work");
    }

    private static void completed() {
        SimulationResult result = result();
        Check.equal(List.of("P3"), ids(at(result, 5).completed()), "first completion");
        Check.equal(List.of(EventType.COMPLETION, EventType.DISPATCH), at(result, 5).transfers().stream()
                .map(ProcessFlowModel.Transfer::eventType).toList(), "completion then dispatch");
        ProcessFlowModel finished = at(result, 10);
        Check.equal("Finished", finished.cpuLabel(), "CPU finished");
        Check.equal(List.of(), finished.cpu(), "no running process");
        Check.equal(List.of(), finished.ready(), "empty final queue");
        Check.equal(List.of("P3", "P2", "P1"), ids(finished.completed()), "completion-time order");
    }

    private static void idle() {
        SimulationResult idle = new SchedulerEngine().simulate(Fixtures.f02(), AlgorithmType.RR);
        ProcessFlowModel zero = at(idle, 0);
        Check.equal("Idle", zero.cpuLabel(), "initial idle CPU");
        Check.equal(List.of(), zero.transfers(), "idle is not a process transfer");
        Check.isTrue(zero.roundRobin(), "RR route present");
        for (AlgorithmType type : List.of(AlgorithmType.FCFS, AlgorithmType.SJF)) {
            ProcessFlowModel model = at(new SchedulerEngine().simulate(Fixtures.f01(2), type), 2);
            Check.isFalse(model.roundRobin(), "no return route for " + type);
        }
    }

    private static void update(ProcessFlowPanel panel, SimulationResult result, int time, PlaybackState state) {
        panel.setSnapshot(result, SnapshotCalculator.at(result, time), state, 1000);
    }

    private static void settlement() {
        long[] clock = {0};
        ProcessFlowPanel panel = new ProcessFlowPanel(() -> clock[0]);
        SimulationResult result = result();
        update(panel, result, 0, PlaybackState.READY);
        Check.isFalse(panel.hasPendingTransfers(), "load settled");
        update(panel, result, 1, PlaybackState.PAUSED);
        Check.isTrue(panel.hasPendingTransfers(), "step replay pending");
        clock[0] += 200_000_000L;
        panel.advanceAnimation();
        Check.isTrue(panel.progress() > 0 && panel.progress() < 1, "intermediate marker position");
        ProcessFlowModel before = panel.flowModel();
        panel.setAnimationEnabled(false);
        Check.isFalse(panel.hasPendingTransfers(), "animation off stops");
        Check.same(before, panel.flowModel(), "toggle preserves exact station model");
        update(panel, result, 2, PlaybackState.PAUSED);
        Check.isFalse(panel.hasPendingTransfers(), "off remains static");
        panel.setAnimationEnabled(true);
        panel.replayTransfers();
        Check.isTrue(panel.hasPendingTransfers(), "explicit replay");
        update(panel, result, 9, PlaybackState.PAUSED);
        Check.isFalse(panel.hasPendingTransfers(), "large jump settled");
        panel.settleNextUpdate();
        update(panel, result, 10, PlaybackState.FINISHED);
        Check.isFalse(panel.hasPendingTransfers(), "one-unit skip also settled");
        update(panel, result, 0, PlaybackState.READY);
        Check.isFalse(panel.hasPendingTransfers(), "reset settled");
        panel.clear();
        Check.equal(null, panel.flowModel(), "clear drops old flow");
    }

    private static void pause() {
        long[] clock = {0};
        ProcessFlowPanel panel = new ProcessFlowPanel(() -> clock[0]);
        PlaybackController playback = new PlaybackController();
        SimulationResult result = result();
        playback.load(result);
        update(panel, result, 0, playback.state());
        playback.play();
        playback.tick();
        update(panel, result, playback.time(), playback.state());
        clock[0] = 200_000_000L;
        panel.advanceAnimation();
        playback.pause();
        update(panel, result, 1, playback.state());
        double frozen = panel.progress();
        clock[0] += 400_000_000L;
        panel.advanceAnimation();
        Check.equal(frozen, panel.progress(), "paused marker frozen");
        playback.play();
        update(panel, result, 1, playback.state());
        clock[0] += 100_000_000L;
        panel.advanceAnimation();
        Check.isTrue(panel.progress() > frozen, "resume continues marker");
        Check.equal(1, playback.time(), "render ticks never advance simulation clock");
        Check.same(result, playback.result().orElseThrow(), "result identity unchanged");
        panel.stopAnimation();
    }

    private static void pacing() {
        long[] clock = {0};
        ProcessFlowPanel panel = new ProcessFlowPanel(() -> clock[0]);
        SimulationResult result = result();
        panel.setSnapshot(result, SnapshotCalculator.at(result, 1), PlaybackState.PLAYING, 2000);
        panel.setSnapshot(result, SnapshotCalculator.at(result, 2), PlaybackState.PLAYING, 2000);
        Check.equal(2950, panel.millisBeforeAdvance(), "three transfers and a reading hold");
        clock[0] = 900_000_000L;
        panel.advanceAnimation();
        Check.equal(1.0 / 3, panel.progress(), "one transfer after 900 ms");
        Check.equal(2050, panel.millisBeforeAdvance(), "two transfers and a reading hold remain");
        Check.equal(2950, panel.replayGuidedTransfers(false), "guided transfers get the same budget");
        clock[0] += 900_000_000L;
        panel.pauseGuidedReplay();
        clock[0] += 400_000_000L;
        panel.advanceAnimation();
        Check.equal(1.0 / 3, panel.progress(), "guided pause keeps the marker in place");
        Check.equal(2050, panel.replayGuidedTransfers(true), "guided resume preserves transfer progress");
        panel.setAnimationEnabled(false);
        Check.equal(0, panel.millisBeforeAdvance(), "disabled animation removes the hold");
    }

    private static void render() {
        SimulationResult result = result();
        ProcessFlowPanel panel = new ProcessFlowPanel();
        update(panel, result, 2, PlaybackState.PAUSED);
        for (int width : new int[]{800, 1100}) { paint(panel, width); }
        String description = panel.getAccessibleContext().getAccessibleDescription();
        Check.isTrue(description.contains("READY: P3 P1"), "accessible queue order");
        Check.isTrue(description.contains("CPU: P2"), "accessible CPU");
        SimulationResult large = new SchedulerEngine().simulate(ExampleWorkloads.all().get(5).scenario(),
                AlgorithmType.RR);
        update(panel, large, large.makespan(), PlaybackState.FINISHED);
        paint(panel, 1100);
        Check.equal(100, panel.flowModel().completed().size(), "dense count includes hidden chips");
        Check.isTrue(panel.getAccessibleContext().getAccessibleDescription().contains("P100"),
                "full accessible process list");
        panel.stopAnimation();
    }

    private static void paint(ProcessFlowPanel panel, int width) {
        panel.setSize(width, 360);
        layout(panel);
        BufferedImage image = new BufferedImage(width, 360, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = image.createGraphics();
        try { panel.paint(graphics); } finally { graphics.dispose(); }
    }

    private static void layout(Container parent) {
        parent.doLayout();
        for (Component component : parent.getComponents()) {
            if (component instanceof Container child) { layout(child); }
        }
    }
}
