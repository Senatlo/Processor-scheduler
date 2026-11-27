package scheduler.engine;

import java.util.ArrayList;
import java.util.List;

import scheduler.model.AlgorithmType;
import scheduler.model.ProcessSpec;
import scheduler.model.Scenario;

/**
 * An independent, tick-by-tick scheduler used as the oracle of TC-ENG-18 (QA-01 §3). It shares no code with the
 * event-driven engine: it advances one time unit at a time and makes every decision at a unit boundary, written
 * directly from the DES-03 §4 rules before the engine existed. The queue recording ({@code queueAt}) was added after
 * the ECC review, from DES-03 §7.
 */
final class ReferenceSimulator {

    /**
     * The trace as text ("P1[0,2) IDLE[2,4)"), one metric row per process ("P1 A B S C T W R"), and the ready queue
     * after all decisions at each instant t (index t): front to back, or in pick order for SJF.
     */
    record Outcome(String trace, List<String> metricRows, List<List<String>> queueAt) {
    }

    private ReferenceSimulator() {
    }

    static Outcome run(Scenario scenario, AlgorithmType algorithm) {
        List<ProcessSpec> processes = scenario.processes();
        int n = processes.size();
        int quantum = scenario.quantum();
        int[] remaining = new int[n];
        int[] firstStart = new int[n];
        int[] completion = new int[n];
        for (int i = 0; i < n; i++) {
            remaining[i] = processes.get(i).burstTime();
            firstStart[i] = -1;
            completion[i] = -1;
        }
        List<Integer> ready = new ArrayList<>();
        List<List<String>> queueAt = new ArrayList<>();
        StringBuilder trace = new StringBuilder();
        int running = -1;
        int sliceStart = 0;
        int used = 0;
        int idleStart = -1;
        int finished = 0;
        for (int t = 0; ; t++) {
            int preempted = -1;
            if (running >= 0 && remaining[running] == 0) {
                completion[running] = t;
                finished++;
                append(trace, processes.get(running).id(), sliceStart, t);
                running = -1;
            } else if (running >= 0 && algorithm == AlgorithmType.RR && used == quantum) {
                append(trace, processes.get(running).id(), sliceStart, t);
                preempted = running;
                running = -1;
            }
            for (int i = 0; i < n; i++) {
                if (processes.get(i).arrivalTime() == t) {
                    ready.add(i);
                }
            }
            if (preempted >= 0) {
                ready.add(preempted); // the preempted process goes behind arrivals at the same boundary
            }
            if (finished == n) {
                queueAt.add(names(algorithm, ready, processes));
                break;
            }
            if (running < 0 && !ready.isEmpty()) {
                if (idleStart >= 0) {
                    append(trace, "IDLE", idleStart, t);
                    idleStart = -1;
                }
                running = ready.remove(pickIndex(algorithm, ready, processes));
                sliceStart = t;
                used = 0;
                if (firstStart[running] < 0) {
                    firstStart[running] = t;
                }
            }
            queueAt.add(names(algorithm, ready, processes));
            if (running < 0) {
                if (idleStart < 0) {
                    idleStart = t;
                }
            } else {
                remaining[running]--;
                used++;
            }
        }
        List<String> rows = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            ProcessSpec p = processes.get(i);
            int turnaround = completion[i] - p.arrivalTime();
            rows.add(p.id() + " " + p.arrivalTime() + " " + p.burstTime() + " " + firstStart[i] + " " + completion[i]
                    + " " + turnaround + " " + (turnaround - p.burstTime()) + " " + (firstStart[i] - p.arrivalTime()));
        }
        return new Outcome(trace.toString().trim(), rows, queueAt);
    }

    /** The ready processes' IDs: in queue order for FCFS and RR, in (burst, arrival, input order) for SJF. */
    private static List<String> names(AlgorithmType algorithm, List<Integer> ready, List<ProcessSpec> processes) {
        List<Integer> order = new ArrayList<>(ready);
        if (algorithm == AlgorithmType.SJF) {
            List<Integer> sorted = new ArrayList<>();
            while (!order.isEmpty()) {
                sorted.add(order.remove(pickIndex(AlgorithmType.SJF, order, processes)));
            }
            order = sorted;
        }
        List<String> ids = new ArrayList<>();
        for (int i : order) {
            ids.add(processes.get(i).id());
        }
        return ids;
    }

    /** Position in {@code ready} of the next process: the front for FCFS and RR, the shortest job for SJF. */
    private static int pickIndex(AlgorithmType algorithm, List<Integer> ready, List<ProcessSpec> processes) {
        if (algorithm != AlgorithmType.SJF) {
            return 0;
        }
        int best = 0;
        for (int k = 1; k < ready.size(); k++) {
            ProcessSpec candidate = processes.get(ready.get(k));
            ProcessSpec current = processes.get(ready.get(best));
            boolean shorter = candidate.burstTime() < current.burstTime();
            boolean sameBurstEarlier = candidate.burstTime() == current.burstTime()
                    && (candidate.arrivalTime() < current.arrivalTime()
                    || (candidate.arrivalTime() == current.arrivalTime() && ready.get(k) < ready.get(best)));
            if (shorter || sameBurstEarlier) {
                best = k;
            }
        }
        return best;
    }

    private static void append(StringBuilder trace, String label, int start, int end) {
        trace.append(label).append('[').append(start).append(',').append(end).append(") ");
    }
}
