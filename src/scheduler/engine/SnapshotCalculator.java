package scheduler.engine;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import scheduler.model.ExecutionSlice;
import scheduler.model.ProcessMetrics;
import scheduler.model.ProcessState;
import scheduler.model.ProcessStatus;
import scheduler.model.ReadyQueueSnapshot;
import scheduler.model.SimulationEvent;
import scheduler.model.SimulationResult;
import scheduler.model.SliceKind;
import scheduler.model.TimelineSnapshot;

/**
 * What the GUI shows at clock t, derived from an immutable result (DES-03 §10; FR-PLAY-06…09): the state after all
 * events at t. A pure function; binary searches find the slice, queue snapshot and visible event count.
 */
public final class SnapshotCalculator {

    private SnapshotCalculator() {
    }

    /** <b>Pre:</b> {@code 0 <= t <= r.makespan()}. */
    public static TimelineSnapshot at(SimulationResult r, int t) {
        int makespan = r.makespan();
        if (t < 0 || t > makespan) {
            throw new IllegalArgumentException("t must be in [0, " + makespan + "], got " + t);
        }
        List<ExecutionSlice> slices = r.slices();
        int current = lastIndexStartingAtOrBefore(slices, t);
        boolean finished = t == makespan;
        String running = null;
        boolean idle = false;
        if (!finished) {
            ExecutionSlice slice = slices.get(current);
            if (slice.kind() == SliceKind.PROCESS) {
                running = slice.processId();
            } else {
                idle = true;
            }
        }
        return new TimelineSnapshot(t, makespan, running, idle, finished, statuses(r, t, current, running),
                queueAt(r.queueSnapshots(), t), visibleEvents(r.events(), t));
    }

    /** DES-03 §10 process state and remaining burst at t, in input order; slices up to {@code current} are scanned. */
    private static List<ProcessStatus> statuses(SimulationResult r, int t, int current, String running) {
        Map<String, Integer> executed = new HashMap<>();
        for (int i = 0; i <= current; i++) {
            ExecutionSlice s = r.slices().get(i);
            if (s.kind() == SliceKind.PROCESS) {
                executed.merge(s.processId(), Math.max(0, Math.min(s.end(), t) - s.start()), Integer::sum);
            }
        }
        List<ProcessStatus> statuses = new ArrayList<>(r.processMetrics().size());
        for (ProcessMetrics m : r.processMetrics()) {
            ProcessState state;
            if (m.arrivalTime() > t) {
                state = ProcessState.NOT_ARRIVED;
            } else if (m.completionTime() <= t) {
                state = ProcessState.COMPLETED;
            } else if (m.processId().equals(running)) {
                state = ProcessState.RUNNING;
            } else {
                state = ProcessState.READY;
            }
            int remaining = m.burstTime() - executed.getOrDefault(m.processId(), 0);
            statuses.add(new ProcessStatus(m.processId(), state, remaining));
        }
        return statuses;
    }

    private static int lastIndexStartingAtOrBefore(List<ExecutionSlice> slices, int t) {
        int low = 0;
        int high = slices.size() - 1;
        int found = -1;
        while (low <= high) {
            int middle = (low + high) >>> 1;
            if (slices.get(middle).start() <= t) {
                found = middle;
                low = middle + 1;
            } else {
                high = middle - 1;
            }
        }
        return found;
    }

    /** The latest snapshot with time <= t (DES-03 §7). */
    private static List<String> queueAt(List<ReadyQueueSnapshot> snapshots, int t) {
        int low = 0;
        int high = snapshots.size() - 1;
        List<String> found = List.of();
        while (low <= high) {
            int middle = (low + high) >>> 1;
            if (snapshots.get(middle).time() <= t) {
                found = snapshots.get(middle).processIds();
                low = middle + 1;
            } else {
                high = middle - 1;
            }
        }
        return found;
    }

    /** The number of events with time <= t; events are sorted by time. */
    private static int visibleEvents(List<SimulationEvent> events, int t) {
        int low = 0;
        int high = events.size();
        while (low < high) {
            int middle = (low + high) >>> 1;
            if (events.get(middle).time() <= t) {
                low = middle + 1;
            } else {
                high = middle;
            }
        }
        return low;
    }
}
