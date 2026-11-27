package scheduler.engine;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import scheduler.model.AlgorithmType;
import scheduler.model.ExecutionSlice;
import scheduler.model.ProcessMetrics;
import scheduler.model.ProcessSpec;
import scheduler.model.ReadyQueueSnapshot;
import scheduler.model.SimulationEvent;
import scheduler.model.SimulationResult;
import scheduler.model.SliceKind;

/**
 * Checks the trace invariants I1–I10 of DES-03 §9 (FR-ENG-11). A non-empty answer means an engine defect, so a
 * wrong schedule is never shown silently. Stateless; work is linear in the trace size, plus a binary search per
 * snapshot.
 */
public final class TraceInvariantChecker {

    /** Longer lists are cut, so a badly broken trace cannot produce a huge exception message. */
    private static final int MAX_REPORTED = 20;

    private TraceInvariantChecker() {
    }

    /** One description per violated invariant, each starting with its ID; empty when the result is valid. */
    public static List<String> check(SimulationResult r) {
        List<String> found = new ArrayList<>();
        Map<String, ProcessSpec> byId = new HashMap<>();
        for (ProcessSpec p : r.scenario().processes()) {
            byId.put(p.id(), p);
        }
        checkTimeline(r, found);
        Map<String, Integer> completion = checkProcessSlices(r, byId, found);
        checkIdleSlices(r, found);
        checkMetrics(r, completion, found);
        checkEvents(r, found);
        checkSnapshots(r, byId, completion, found);
        if (found.size() > MAX_REPORTED) {
            int hidden = found.size() - MAX_REPORTED;
            List<String> cut = new ArrayList<>(found.subList(0, MAX_REPORTED));
            cut.add("... and " + hidden + " more");
            return cut;
        }
        return found;
    }

    /** I1 and I6. */
    private static void checkTimeline(SimulationResult r, List<String> found) {
        List<ExecutionSlice> slices = r.slices();
        int makespan = r.makespan();
        if (slices.isEmpty()) {
            found.add("I1 the trace has no slices");
            return;
        }
        if (slices.get(0).start() != 0) {
            found.add("I1 the first slice starts at " + slices.get(0).start());
        }
        for (int i = 1; i < slices.size(); i++) {
            if (slices.get(i).start() != slices.get(i - 1).end()) {
                found.add("I1 gap or overlap at slice " + i + " [" + slices.get(i).start() + ","
                        + slices.get(i).end() + ")");
            }
        }
        if (slices.get(slices.size() - 1).end() != makespan) {
            found.add("I1 the last slice ends at " + slices.get(slices.size() - 1).end() + ", Cmax is " + makespan);
        }
        long burst = r.scenario().processes().stream().mapToLong(ProcessSpec::burstTime).sum();
        long idle = slices.stream().filter(s -> s.kind() == SliceKind.IDLE).mapToLong(ExecutionSlice::length).sum();
        if (r.summary().busyTime() != burst || makespan - burst != idle || r.summary().idleTime() != idle) {
            found.add("I6 busy " + r.summary().busyTime() + " / idle " + r.summary().idleTime()
                    + " do not match bursts " + burst + " and idle slices " + idle);
        }
    }

    /** I2, I3, I8 and I9; returns the completion time (end of the last slice) of each process. */
    private static Map<String, Integer> checkProcessSlices(SimulationResult r, Map<String, ProcessSpec> byId,
                                                           List<String> found) {
        Map<String, Integer> executed = new HashMap<>();
        Map<String, Integer> sliceCount = new HashMap<>();
        Map<String, Integer> lastEnd = new HashMap<>();
        boolean roundRobin = r.algorithm() == AlgorithmType.RR;
        for (ExecutionSlice s : r.slices()) {
            if (s.kind() != SliceKind.PROCESS) {
                continue;
            }
            ProcessSpec p = byId.get(s.processId());
            if (p == null) {
                found.add("I2 slice of unknown process " + s.processId());
                continue;
            }
            if (s.start() < p.arrivalTime()) {
                found.add("I3 " + p.id() + " runs at " + s.start() + " before arriving at " + p.arrivalTime());
            }
            if (roundRobin && s.length() > r.quantum()) {
                found.add("I8 slice of " + p.id() + " at " + s.start() + " is longer than q=" + r.quantum());
            }
            executed.merge(p.id(), s.length(), Integer::sum);
            sliceCount.merge(p.id(), 1, Integer::sum);
            lastEnd.put(p.id(), s.end());
        }
        for (ProcessSpec p : r.scenario().processes()) {
            if (executed.getOrDefault(p.id(), 0) != p.burstTime()) {
                found.add("I2 " + p.id() + " runs " + executed.getOrDefault(p.id(), 0) + " units, burst "
                        + p.burstTime());
            }
            if (!roundRobin && sliceCount.getOrDefault(p.id(), 0) != 1) {
                found.add("I9 " + p.id() + " has " + sliceCount.getOrDefault(p.id(), 0) + " slices");
            }
        }
        if (roundRobin) {
            checkShortSlices(r, lastEnd, found);
        }
        return lastEnd;
    }

    /** I8, second part: an RR slice shorter than q must end in the process's completion. */
    private static void checkShortSlices(SimulationResult r, Map<String, Integer> lastEnd, List<String> found) {
        for (ExecutionSlice s : r.slices()) {
            boolean shortSlice = s.kind() == SliceKind.PROCESS && s.length() < r.quantum();
            if (shortSlice && !Integer.valueOf(s.end()).equals(lastEnd.get(s.processId()))) {
                found.add("I8 short slice of " + s.processId() + " at " + s.start() + " does not end in completion");
            }
        }
    }

    /** I4: idle slices are maximal, never leave a ready process waiting and end at an arrival. */
    private static void checkIdleSlices(SimulationResult r, List<String> found) {
        Set<Integer> arrivalTimes = new HashSet<>();
        for (ProcessSpec p : r.scenario().processes()) {
            arrivalTimes.add(p.arrivalTime());
        }
        Map<String, Integer> executedSoFar = new HashMap<>();
        List<ExecutionSlice> slices = r.slices();
        for (int i = 0; i < slices.size(); i++) {
            ExecutionSlice s = slices.get(i);
            if (s.kind() == SliceKind.PROCESS) {
                executedSoFar.merge(s.processId(), s.length(), Integer::sum);
                continue;
            }
            if (i > 0 && slices.get(i - 1).kind() == SliceKind.IDLE) {
                found.add("I4 adjacent idle slices at " + s.start());
            }
            if (!arrivalTimes.contains(s.end())) {
                found.add("I4 idle slice [" + s.start() + "," + s.end() + ") does not end at an arrival");
            }
            for (ProcessSpec p : r.scenario().processes()) {
                if (p.arrivalTime() <= s.start() && executedSoFar.getOrDefault(p.id(), 0) < p.burstTime()) {
                    found.add("I4 " + p.id() + " is unfinished while the CPU idles at " + s.start());
                }
            }
        }
    }

    /** I5: the metrics follow from the slices (DES-03 §5.1). */
    private static void checkMetrics(SimulationResult r, Map<String, Integer> completion, List<String> found) {
        Map<String, Integer> firstStart = new HashMap<>();
        for (ExecutionSlice s : r.slices()) {
            if (s.kind() == SliceKind.PROCESS) {
                firstStart.putIfAbsent(s.processId(), s.start());
            }
        }
        for (ProcessMetrics m : r.processMetrics()) {
            boolean matches = Integer.valueOf(m.firstStartTime()).equals(firstStart.get(m.processId()))
                    && Integer.valueOf(m.completionTime()).equals(completion.get(m.processId()))
                    && m.waitingTime() >= 0 && m.responseTime() >= 0 && m.responseTime() <= m.waitingTime();
            if (!matches) {
                found.add("I5 metrics of " + m.processId() + " do not follow from the slices");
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
                SimulationEvent before = events.get(i - 1);
                if (e.time() < before.time() || (e.time() == before.time() && e.sequence() <= before.sequence())) {
                    found.add("I7 event " + e.sequence() + " at " + e.time() + " is out of order");
                }
            }
            switch (e.type()) {
                case ARRIVAL -> arrivals.merge(e.processId(), 1, Integer::sum);
                case COMPLETION -> completions.merge(e.processId(), 1, Integer::sum);
                case DISPATCH -> dispatches++;
                default -> {
                    // the other event types carry no count
                }
            }
        }
        for (ProcessSpec p : r.scenario().processes()) {
            if (arrivals.getOrDefault(p.id(), 0) != 1 || completions.getOrDefault(p.id(), 0) != 1) {
                found.add("I7 " + p.id() + " needs exactly one ARRIVAL and one COMPLETION");
            }
        }
        long processSlices = r.slices().stream().filter(s -> s.kind() == SliceKind.PROCESS).count();
        if (dispatches != processSlices || r.summary().dispatchCount() != dispatches) {
            found.add("I7 " + dispatches + " DISPATCH events, " + processSlices + " process slices, summary "
                    + r.summary().dispatchCount());
        }
    }

    /** I10: a snapshot never holds the running, a completed or a not-yet-arrived process. */
    private static void checkSnapshots(SimulationResult r, Map<String, ProcessSpec> byId,
                                       Map<String, Integer> completion, List<String> found) {
        for (ReadyQueueSnapshot snapshot : r.queueSnapshots()) {
            int t = snapshot.time();
            String running = runningAt(r.slices(), t);
            for (String id : snapshot.processIds()) {
                ProcessSpec p = byId.get(id);
                Integer done = completion.get(id);
                if (p == null || p.arrivalTime() > t || (done != null && done <= t) || id.equals(running)) {
                    found.add("I10 the snapshot at " + t + " contains " + id);
                }
            }
        }
    }

    /** The process whose slice covers unit [t, t+1), or null; slices are sorted by start (binary search). */
    static String runningAt(List<ExecutionSlice> slices, int t) {
        int low = 0;
        int high = slices.size() - 1;
        while (low <= high) {
            int middle = (low + high) >>> 1;
            ExecutionSlice s = slices.get(middle);
            if (t < s.start()) {
                high = middle - 1;
            } else if (t >= s.end()) {
                low = middle + 1;
            } else {
                return s.kind() == SliceKind.PROCESS ? s.processId() : null;
            }
        }
        return null;
    }
}
