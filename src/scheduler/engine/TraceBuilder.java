package scheduler.engine;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import scheduler.model.EventType;
import scheduler.model.ExecutionSlice;
import scheduler.model.ProcessSpec;
import scheduler.model.ReadyQueueSnapshot;
import scheduler.model.SimulationEvent;

/**
 * Collects the slices, events and ready-queue snapshots of one scheduling call (DES-02 §3.2). It owns the DES-03
 * §6.1 message templates. Each event carries the ready queue after it, and only the last queue per instant is
 * kept, which is the state "after all events at t" (DES-03 §7).
 */
final class TraceBuilder {

    /** The DISPATCH tie notes of DES-03 §6.1. */
    enum TieNote {
        NONE(""),
        FCFS_INPUT_ORDER("tie on arrival time broken by input order"),
        SJF_INPUT_ORDER("tie on burst and arrival broken by input order"),
        SJF_EARLIER_ARRIVAL("tie on burst broken by earlier arrival");

        private final String text;

        TieNote(String text) {
            this.text = text;
        }
    }

    private final List<ExecutionSlice> slices = new ArrayList<>();
    private final List<SimulationEvent> events = new ArrayList<>();
    private final Map<Integer, List<String>> snapshots = new LinkedHashMap<>();
    private int sequence;

    void arrival(ProcessSpec p, List<String> queue) {
        emit(p.arrivalTime(), EventType.ARRIVAL, p.id(),
                p.id() + " arrives (burst " + p.burstTime() + ") and joins the ready queue.", queue);
    }

    void dispatchFcfs(int time, ProcessSpec p, TieNote note, List<String> queue) {
        emit(time, EventType.DISPATCH, p.id(), withNote("CPU dispatches " + p.id()
                + ": FCFS selects the earliest-arriving ready process (arrival " + p.arrivalTime() + ")", note), queue);
    }

    void dispatchSjf(int time, ProcessSpec p, TieNote note, List<String> queue) {
        emit(time, EventType.DISPATCH, p.id(), withNote("CPU dispatches " + p.id()
                + ": SJF selects the shortest burst among ready processes (burst " + p.burstTime() + ")", note), queue);
    }

    void dispatchRr(int time, ProcessSpec p, int quantum, int remaining, List<String> queue) {
        String units = quantum == 1 ? "1 time unit" : quantum + " time units";
        emit(time, EventType.DISPATCH, p.id(), "CPU dispatches " + p.id()
                + " from the front of the ready queue for up to " + units + " (remaining " + remaining + ").", queue);
    }

    void quantumExpired(int time, ProcessSpec p, int quantum, int remaining, List<String> queue) {
        emit(time, EventType.QUANTUM_EXPIRED, p.id(), p.id() + " used its full quantum of " + quantum + "; "
                + (remaining == 1 ? "1 time unit remains" : remaining + " time units remain") + ".", queue);
    }

    void requeue(int time, ProcessSpec p, List<String> queue) {
        emit(time, EventType.REQUEUE, p.id(), p.id() + " moves to the back of the ready queue.", queue);
    }

    void completion(int time, ProcessSpec p, List<String> queue) {
        int turnaround = time - p.arrivalTime();
        emit(time, EventType.COMPLETION, p.id(), p.id() + " completes (turnaround " + turnaround + ", waiting "
                + (turnaround - p.burstTime()) + ").", queue);
    }

    /** CPU_IDLE at {@code time} and the IDLE slice {@code [time, until)}. */
    void idle(int time, int until, List<String> queue) {
        emit(time, EventType.CPU_IDLE, null, "No process is ready; the CPU is idle until time " + until + ".", queue);
        slices.add(ExecutionSlice.idle(time, until));
    }

    /** Records the PROCESS slice {@code [start, start + length)} and returns its end (DES-03 §8.2: no overflow). */
    int processSlice(String processId, int start, int length) {
        int end = Math.addExact(start, length);
        slices.add(ExecutionSlice.process(processId, start, end));
        return end;
    }

    void simulationEnd(int time, int processCount, List<String> queue) {
        emit(time, EventType.SIMULATION_END, null,
                "All " + processCount + " processes have completed. Makespan " + time + ".", queue);
    }

    ScheduleTrace build() {
        List<ReadyQueueSnapshot> queueSnapshots = new ArrayList<>(snapshots.size());
        snapshots.forEach((time, ids) -> queueSnapshots.add(new ReadyQueueSnapshot(time, ids)));
        return new ScheduleTrace(slices, events, queueSnapshots);
    }

    private void emit(int time, EventType type, String processId, String message, List<String> queue) {
        events.add(new SimulationEvent(sequence++, time, type, processId, message));
        snapshots.put(time, List.copyOf(queue));
    }

    private static String withNote(String base, TieNote note) {
        return note == TieNote.NONE ? base + "." : base + "; " + note.text + ".";
    }
}
