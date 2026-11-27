package scheduler.engine;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import scheduler.model.AlgorithmType;
import scheduler.model.EventType;
import scheduler.model.ExecutionSlice;
import scheduler.model.ProcessMetrics;
import scheduler.model.ProcessSpec;
import scheduler.model.ReadyQueueSnapshot;
import scheduler.model.SimulationEvent;
import scheduler.model.SimulationResult;
import scheduler.model.SliceKind;

/**
 * A test-side checker of the DES-03 §9 invariants I1–I10 for TC-ENG-17, written from the specification before the
 * production {@code TraceInvariantChecker}. It works on a per-time-unit ownership array instead of on slices, so a
 * mistake shared by both checkers is less likely.
 */
final class IndependentInvariantChecker {

    private IndependentInvariantChecker() {
    }

    static List<String> violations(SimulationResult r) {
        List<String> found = new ArrayList<>();
        int cmax = r.makespan();
        int position = 0;
        for (ExecutionSlice slice : r.slices()) {
            if (slice.start() != position) {
                found.add("I1 slice starts at " + slice.start() + " instead of " + position);
            }
            position = slice.end();
        }
        if (position != cmax) {
            found.add("I1 the trace ends at " + position + " instead of Cmax " + cmax);
        }
        if (!found.isEmpty()) {
            return found; // the unit array below needs a contiguous trace
        }
        String[] owner = new String[cmax];
        for (ExecutionSlice slice : r.slices()) {
            for (int unit = slice.start(); unit < slice.end(); unit++) {
                owner[unit] = slice.kind() == SliceKind.PROCESS ? slice.processId() : null;
            }
        }
        Map<String, int[]> spans = unitSpans(r, owner, found);
        checkIdle(r, owner, found);
        checkMetrics(r, spans, owner, found);
        checkEvents(r, found);
        checkSliceShapes(r, spans, found);
        checkSnapshots(r, spans, owner, found);
        return found;
    }

    /** I2 and I3, and each process's {first unit, last unit + 1, units} from the ownership array. */
    private static Map<String, int[]> unitSpans(SimulationResult r, String[] owner, List<String> found) {
        Map<String, int[]> spans = new HashMap<>();
        for (int unit = 0; unit < owner.length; unit++) {
            if (owner[unit] != null) {
                int[] span = spans.computeIfAbsent(owner[unit], id -> new int[] {-1, -1, 0});
                if (span[0] < 0) {
                    span[0] = unit;
                }
                span[1] = unit + 1;
                span[2]++;
            }
        }
        for (ProcessSpec p : r.scenario().processes()) {
            int[] span = spans.get(p.id());
            if (span == null || span[2] != p.burstTime()) {
                found.add("I2 " + p.id() + " runs " + (span == null ? 0 : span[2]) + " units, burst " + p.burstTime());
            } else if (span[0] < p.arrivalTime()) {
                found.add("I3 " + p.id() + " runs at " + span[0] + " before its arrival " + p.arrivalTime());
            }
        }
        return spans;
    }

    /** I4 and I6. */
    private static void checkIdle(SimulationResult r, String[] owner, List<String> found) {
        List<ExecutionSlice> slices = r.slices();
        Set<Integer> arrivals = new HashSet<>();
        long totalBurst = 0;
        for (ProcessSpec p : r.scenario().processes()) {
            arrivals.add(p.arrivalTime());
            totalBurst += p.burstTime();
        }
        int idleUnits = 0;
        for (String unitOwner : owner) {
            if (unitOwner == null) {
                idleUnits++;
            }
        }
        for (int i = 0; i < slices.size(); i++) {
            ExecutionSlice slice = slices.get(i);
            if (slice.kind() != SliceKind.IDLE) {
                continue;
            }
            if (i > 0 && slices.get(i - 1).kind() == SliceKind.IDLE) {
                found.add("I4 two adjacent idle slices at " + slice.start());
            }
            if (!arrivals.contains(slice.end())) {
                found.add("I4 idle slice ends at " + slice.end() + ", which is no arrival time");
            }
            for (ProcessSpec p : r.scenario().processes()) {
                if (p.arrivalTime() <= slice.start() && unitsBefore(owner, p.id(), slice.start()) < p.burstTime()) {
                    found.add("I4 " + p.id() + " is ready but the CPU idles at " + slice.start());
                }
            }
        }
        if (r.summary().busyTime() != totalBurst || owner.length - idleUnits != totalBurst) {
            found.add("I6 busy time differs from the total burst " + totalBurst);
        }
        if (r.summary().idleTime() != idleUnits) {
            found.add("I6 idle time " + r.summary().idleTime() + " differs from " + idleUnits + " idle units");
        }
    }

    /** I5: the metrics follow from the ownership array. */
    private static void checkMetrics(SimulationResult r, Map<String, int[]> spans, String[] owner, List<String> found) {
        for (ProcessMetrics m : r.processMetrics()) {
            int[] span = spans.get(m.processId());
            if (span == null || m.firstStartTime() != span[0] || m.completionTime() != span[1]) {
                found.add("I5 " + m.processId() + " has the wrong first start or completion");
                continue;
            }
            boolean formulas = m.turnaroundTime() == m.completionTime() - m.arrivalTime()
                    && m.waitingTime() == m.turnaroundTime() - m.burstTime()
                    && m.responseTime() == m.firstStartTime() - m.arrivalTime()
                    && m.responseTime() >= 0 && m.responseTime() <= m.waitingTime();
            if (!formulas) {
                found.add("I5 " + m.processId() + " breaks a DES-03 section 5.1 formula");
            }
        }
    }

    /** I7. */
    private static void checkEvents(SimulationResult r, List<String> found) {
        List<SimulationEvent> events = r.events();
        Map<String, Integer> arrivals = new HashMap<>();
        Map<String, Integer> completions = new HashMap<>();
        int dispatches = 0;
        for (int i = 0; i < events.size(); i++) {
            SimulationEvent e = events.get(i);
            if (i > 0) {
                SimulationEvent previous = events.get(i - 1);
                boolean ordered = e.time() > previous.time()
                        || (e.time() == previous.time() && e.sequence() > previous.sequence());
                if (!ordered) {
                    found.add("I7 event " + e.sequence() + " is out of (time, sequence) order");
                }
            }
            if (e.type() == EventType.ARRIVAL) {
                arrivals.merge(e.processId(), 1, Integer::sum);
            } else if (e.type() == EventType.COMPLETION) {
                completions.merge(e.processId(), 1, Integer::sum);
            } else if (e.type() == EventType.DISPATCH) {
                dispatches++;
            }
        }
        for (ProcessSpec p : r.scenario().processes()) {
            if (arrivals.getOrDefault(p.id(), 0) != 1 || completions.getOrDefault(p.id(), 0) != 1) {
                found.add("I7 " + p.id() + " needs exactly one ARRIVAL and one COMPLETION");
            }
        }
        long processSlices = r.slices().stream().filter(s -> s.kind() == SliceKind.PROCESS).count();
        if (dispatches != processSlices) {
            found.add("I7 " + dispatches + " DISPATCH events for " + processSlices + " process slices");
        }
    }

    /** I8 and I9. */
    private static void checkSliceShapes(SimulationResult r, Map<String, int[]> spans, List<String> found) {
        Map<String, Integer> sliceCount = new HashMap<>();
        for (ExecutionSlice slice : r.slices()) {
            if (slice.kind() != SliceKind.PROCESS) {
                continue;
            }
            sliceCount.merge(slice.processId(), 1, Integer::sum);
            if (r.algorithm() == AlgorithmType.RR) {
                int q = r.quantum();
                if (slice.length() > q) {
                    found.add("I8 slice of " + slice.processId() + " is longer than q=" + q);
                } else if (slice.length() < q && slice.end() != spans.get(slice.processId())[1]) {
                    found.add("I8 short slice of " + slice.processId() + " does not end in its completion");
                }
            }
        }
        if (r.algorithm() != AlgorithmType.RR) {
            for (ProcessSpec p : r.scenario().processes()) {
                if (sliceCount.getOrDefault(p.id(), 0) != 1) {
                    found.add("I9 " + p.id() + " has " + sliceCount.getOrDefault(p.id(), 0) + " slices");
                }
            }
        }
    }

    /** I10. */
    private static void checkSnapshots(SimulationResult r, Map<String, int[]> spans, String[] owner,
                                       List<String> found) {
        Map<String, ProcessSpec> byId = new HashMap<>();
        for (ProcessSpec p : r.scenario().processes()) {
            byId.put(p.id(), p);
        }
        for (ReadyQueueSnapshot snapshot : r.queueSnapshots()) {
            int t = snapshot.time();
            for (String id : snapshot.processIds()) {
                ProcessSpec p = byId.get(id);
                int[] span = spans.get(id);
                boolean running = t < owner.length && id.equals(owner[t]);
                if (p == null || span == null || p.arrivalTime() > t || span[1] <= t || running) {
                    found.add("I10 snapshot at " + t + " wrongly contains " + id);
                }
            }
        }
    }

    /**
     * Checks beyond I1–I10 (QA-02 §5.7, added after the ECC review): snapshot completeness and order, event times,
     * the DES-03 §6.2 same-instant order and idle slices without arrivals. These checks assume I1–I10, so any
     * {@link #violations} are returned instead.
     */
    static List<String> consistency(SimulationResult r) {
        List<String> invariants = violations(r);
        if (!invariants.isEmpty()) {
            return invariants;
        }
        List<String> found = new ArrayList<>();
        int cmax = r.makespan();
        String[] owner = new String[cmax];
        Map<String, Integer> completion = new HashMap<>();
        for (ExecutionSlice slice : r.slices()) {
            for (int unit = slice.start(); unit < slice.end(); unit++) {
                owner[unit] = slice.kind() == SliceKind.PROCESS ? slice.processId() : null;
            }
            if (slice.kind() == SliceKind.PROCESS) {
                completion.put(slice.processId(), slice.end());
            }
        }
        Map<String, Integer> inputIndex = new HashMap<>();
        List<ProcessSpec> processes = r.scenario().processes();
        for (int i = 0; i < processes.size(); i++) {
            inputIndex.put(processes.get(i).id(), i);
        }
        checkEventContent(r, completion, found);
        checkInstantOrder(r, inputIndex, found);
        checkSnapshotContent(r, owner, completion, inputIndex, found);
        found.addAll(arrivalsInsideIdle(r));
        return found;
    }

    /** An arrival strictly inside an IDLE slice: the CPU should have dispatched at that arrival. */
    static List<String> arrivalsInsideIdle(SimulationResult r) {
        List<String> found = new ArrayList<>();
        for (ExecutionSlice slice : r.slices()) {
            for (ProcessSpec p : r.scenario().processes()) {
                boolean inside = p.arrivalTime() > slice.start() && p.arrivalTime() < slice.end();
                if (slice.kind() == SliceKind.IDLE && inside) {
                    found.add("consistency: " + p.id() + " arrives inside the idle slice at " + slice.start());
                }
            }
        }
        return found;
    }

    private static void checkEventContent(SimulationResult r, Map<String, Integer> completion, List<String> found) {
        List<SimulationEvent> events = r.events();
        List<ExecutionSlice> run = r.slices().stream().filter(s -> s.kind() == SliceKind.PROCESS).toList();
        List<ExecutionSlice> idle = r.slices().stream().filter(s -> s.kind() == SliceKind.IDLE).toList();
        List<SimulationEvent> dispatches = events.stream().filter(e -> e.type() == EventType.DISPATCH).toList();
        List<SimulationEvent> idles = events.stream().filter(e -> e.type() == EventType.CPU_IDLE).toList();
        Map<String, Integer> arrival = new HashMap<>();
        for (ProcessSpec p : r.scenario().processes()) {
            arrival.put(p.id(), p.arrivalTime());
        }
        for (int i = 0; i < events.size(); i++) {
            SimulationEvent e = events.get(i);
            if (e.sequence() != i) {
                found.add("consistency: event " + i + " has sequence " + e.sequence());
            }
            if (e.type() == EventType.ARRIVAL && e.time() != arrival.get(e.processId())) {
                found.add("consistency: ARRIVAL of " + e.processId() + " at " + e.time());
            }
            if (e.type() == EventType.COMPLETION && !Integer.valueOf(e.time()).equals(completion.get(e.processId()))) {
                found.add("consistency: COMPLETION of " + e.processId() + " at " + e.time());
            }
        }
        checkSliceStarts(run, dispatches, idle, idles, found);
        SimulationEvent last = events.get(events.size() - 1);
        long ends = events.stream().filter(e -> e.type() == EventType.SIMULATION_END).count();
        if (ends != 1 || last.type() != EventType.SIMULATION_END || last.time() != r.makespan()) {
            found.add("consistency: SIMULATION_END must occur once, last, at Cmax");
        }
    }

    /** The k-th DISPATCH starts the k-th PROCESS slice; CPU_IDLE events start exactly the IDLE slices. */
    private static void checkSliceStarts(List<ExecutionSlice> run, List<SimulationEvent> dispatches,
                                         List<ExecutionSlice> idle, List<SimulationEvent> idles, List<String> found) {
        for (int k = 0; k < Math.min(run.size(), dispatches.size()); k++) {
            if (dispatches.get(k).time() != run.get(k).start()
                    || !dispatches.get(k).processId().equals(run.get(k).processId())) {
                found.add("consistency: DISPATCH " + k + " does not start process slice " + k);
            }
        }
        boolean idleMatches = idle.size() == idles.size();
        for (int k = 0; idleMatches && k < idle.size(); k++) {
            idleMatches = idles.get(k).time() == idle.get(k).start();
        }
        if (!idleMatches) {
            found.add("consistency: CPU_IDLE events do not match the idle slices");
        }
    }

    /** DES-03 §6.2: end of slice, arrivals (input order), requeue, dispatch or idle, end. */
    private static void checkInstantOrder(SimulationResult r, Map<String, Integer> inputIndex, List<String> found) {
        List<SimulationEvent> events = r.events();
        for (int i = 1; i < events.size(); i++) {
            SimulationEvent before = events.get(i - 1);
            SimulationEvent e = events.get(i);
            if (before.time() != e.time()) {
                continue;
            }
            if (rank(e.type()) < rank(before.type())) {
                found.add("consistency: " + e.type() + " after " + before.type() + " at " + e.time());
            }
            boolean bothArrivals = e.type() == EventType.ARRIVAL && before.type() == EventType.ARRIVAL;
            if (bothArrivals && inputIndex.get(e.processId()) < inputIndex.get(before.processId())) {
                found.add("consistency: simultaneous arrivals at " + e.time() + " are not in input order");
            }
        }
    }

    private static int rank(EventType type) {
        return switch (type) {
            case COMPLETION, QUANTUM_EXPIRED -> 1;
            case ARRIVAL -> 2;
            case REQUEUE -> 3;
            case DISPATCH, CPU_IDLE -> 4;
            case SIMULATION_END -> 5;
        };
    }

    /** Snapshots at exactly the event instants, each holding exactly the waiting processes (FCFS/SJF in order). */
    private static void checkSnapshotContent(SimulationResult r, String[] owner, Map<String, Integer> completion,
                                             Map<String, Integer> inputIndex, List<String> found) {
        List<Integer> eventInstants = r.events().stream().map(SimulationEvent::time).distinct().toList();
        List<Integer> snapshotTimes = r.queueSnapshots().stream().map(ReadyQueueSnapshot::time).toList();
        if (!eventInstants.equals(snapshotTimes)) {
            found.add("consistency: snapshot times " + snapshotTimes + " differ from event instants " + eventInstants);
        }
        List<ProcessSpec> processes = r.scenario().processes();
        for (ReadyQueueSnapshot snapshot : r.queueSnapshots()) {
            int t = snapshot.time();
            List<ProcessSpec> waiting = new ArrayList<>();
            for (ProcessSpec p : processes) {
                boolean running = t < owner.length && p.id().equals(owner[t]);
                if (p.arrivalTime() <= t && completion.get(p.id()) > t && !running) {
                    waiting.add(p);
                }
            }
            List<String> ids = snapshot.processIds();
            if (new HashSet<>(ids).size() != ids.size()
                    || !new HashSet<>(ids).equals(new HashSet<>(waiting.stream().map(ProcessSpec::id).toList()))) {
                found.add("consistency: snapshot at " + t + " is " + ids + ", expected the set of " + waiting);
                continue;
            }
            if (r.algorithm() == AlgorithmType.FCFS) {
                waiting.sort((a, b) -> a.arrivalTime() != b.arrivalTime() ? a.arrivalTime() - b.arrivalTime()
                        : inputIndex.get(a.id()) - inputIndex.get(b.id()));
            } else if (r.algorithm() == AlgorithmType.SJF) {
                waiting.sort((a, b) -> a.burstTime() != b.burstTime() ? a.burstTime() - b.burstTime()
                        : a.arrivalTime() != b.arrivalTime() ? a.arrivalTime() - b.arrivalTime()
                        : inputIndex.get(a.id()) - inputIndex.get(b.id()));
            } else {
                continue; // RR order depends on requeues; it is compared with the reference simulator instead
            }
            if (!ids.equals(waiting.stream().map(ProcessSpec::id).toList())) {
                found.add("consistency: snapshot at " + t + " is out of order: " + ids);
            }
        }
    }

    private static int unitsBefore(String[] owner, String id, int time) {
        int units = 0;
        for (int unit = 0; unit < time; unit++) {
            if (id.equals(owner[unit])) {
                units++;
            }
        }
        return units;
    }
}
