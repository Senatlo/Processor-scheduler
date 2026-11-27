package scheduler.engine;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

import scheduler.model.AlgorithmType;
import scheduler.model.ProcessSpec;
import scheduler.model.Scenario;

/**
 * First Come, First Served (DES-03 §4.1, FR-ENG-01): a FIFO queue in arrival order; equal arrival times are
 * broken by input order; no preemption. Stateless and safe to call from any thread.
 */
public final class FCFSScheduler implements SchedulingAlgorithm {

    @Override
    public AlgorithmType type() {
        return AlgorithmType.FCFS;
    }

    @Override
    public ScheduleTrace schedule(Scenario scenario) {
        int n = requireProcesses(scenario);
        ArrivalFeed feed = new ArrivalFeed(scenario);
        Deque<ProcessSpec> queue = new ArrayDeque<>();
        TraceBuilder trace = new TraceBuilder();
        int t = 0;
        int done = 0;
        feed.admitUpTo(t, p -> arrive(p, queue, trace));
        while (done < n) {
            if (queue.isEmpty()) {
                int next = feed.nextArrivalTime();
                trace.idle(t, next, ids(queue));
                t = next;
                feed.admitUpTo(t, p -> arrive(p, queue, trace));
            }
            ProcessSpec p = queue.removeFirst();
            boolean tie = queue.stream().anyMatch(other -> other.arrivalTime() == p.arrivalTime());
            trace.dispatchFcfs(t, p, tie ? TraceBuilder.TieNote.FCFS_INPUT_ORDER : TraceBuilder.TieNote.NONE,
                    ids(queue));
            int end = trace.processSlice(p.id(), t, p.burstTime());
            feed.admitBefore(end, arrival -> arrive(arrival, queue, trace));
            t = end;
            done++;
            trace.completion(t, p, ids(queue));
            feed.admitUpTo(t, arrival -> arrive(arrival, queue, trace));
            if (done == n) {
                trace.simulationEnd(t, n, ids(queue));
            }
        }
        return trace.build();
    }

    private static void arrive(ProcessSpec p, Deque<ProcessSpec> queue, TraceBuilder trace) {
        queue.addLast(p);
        trace.arrival(p, ids(queue));
    }

    /** The queue front to back. */
    static List<String> ids(Deque<ProcessSpec> queue) {
        List<String> ids = new ArrayList<>(queue.size());
        for (ProcessSpec p : queue) {
            ids.add(p.id());
        }
        return ids;
    }

    /** <b>Pre:</b> a non-empty scenario (SchedulerEngine checks this first, DES-03 §8.4). */
    static int requireProcesses(Scenario scenario) {
        int n = scenario.processes().size();
        if (n == 0) {
            throw new IllegalArgumentException("A scheduler needs at least one process");
        }
        return n;
    }
}
