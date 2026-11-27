package scheduler.engine;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;

import scheduler.model.AlgorithmType;
import scheduler.model.ProcessSpec;
import scheduler.model.Scenario;

/**
 * Round Robin (DES-03 §4.3, FR-ENG-03) with rules RR-1…RR-4: arrivals join the tail in arrival order; at a slice
 * end, arrivals at that instant join before the preempted process is requeued; a process that finishes exactly at
 * a quantum boundary completes; consecutive slices of one process are never merged. Stateless and thread-safe.
 */
public final class RoundRobinScheduler implements SchedulingAlgorithm {

    @Override
    public AlgorithmType type() {
        return AlgorithmType.RR;
    }

    @Override
    public ScheduleTrace schedule(Scenario scenario) {
        int n = FCFSScheduler.requireProcesses(scenario);
        int quantum = scenario.quantum();
        Map<String, Integer> remaining = new HashMap<>();
        for (ProcessSpec p : scenario.processes()) {
            remaining.put(p.id(), p.burstTime());
        }
        ArrivalFeed feed = new ArrivalFeed(scenario);
        Deque<ProcessSpec> queue = new ArrayDeque<>();
        TraceBuilder trace = new TraceBuilder();
        int t = 0;
        int done = 0;
        feed.admitUpTo(t, p -> arrive(p, queue, trace)); // RR-1
        while (done < n) {
            if (queue.isEmpty()) {
                int next = feed.nextArrivalTime();
                trace.idle(t, next, FCFSScheduler.ids(queue));
                t = next;
                feed.admitUpTo(t, p -> arrive(p, queue, trace));
            }
            ProcessSpec p = queue.removeFirst();
            int left = remaining.get(p.id());
            trace.dispatchRr(t, p, quantum, left, FCFSScheduler.ids(queue));
            int run = Math.min(quantum, left);
            int end = trace.processSlice(p.id(), t, run); // RR-4: every dispatch starts a new slice
            feed.admitBefore(end, arrival -> arrive(arrival, queue, trace));
            t = end;
            left -= run;
            remaining.put(p.id(), left);
            boolean completed = endSlice(t, p, left, quantum, feed, queue, trace);
            if (completed) {
                done++;
            }
            if (done == n) {
                trace.simulationEnd(t, n, FCFSScheduler.ids(queue));
            }
        }
        return trace.build();
    }

    /**
     * The events at the end instant t of a slice, in DES-03 §6.2 order. Returns true when the process completed.
     */
    private static boolean endSlice(int t, ProcessSpec p, int left, int quantum, ArrivalFeed feed,
                                    Deque<ProcessSpec> queue, TraceBuilder trace) {
        if (left == 0) { // RR-3: completion, even exactly at a quantum boundary
            trace.completion(t, p, FCFSScheduler.ids(queue));
            feed.admitUpTo(t, arrival -> arrive(arrival, queue, trace));
            return true;
        }
        trace.quantumExpired(t, p, quantum, left, FCFSScheduler.ids(queue));
        feed.admitUpTo(t, arrival -> arrive(arrival, queue, trace)); // RR-2: boundary arrivals first
        queue.addLast(p);
        trace.requeue(t, p, FCFSScheduler.ids(queue));
        return false;
    }

    private static void arrive(ProcessSpec p, Deque<ProcessSpec> queue, TraceBuilder trace) {
        queue.addLast(p);
        trace.arrival(p, FCFSScheduler.ids(queue));
    }
}
