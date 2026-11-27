package scheduler.engine;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import scheduler.model.AlgorithmType;
import scheduler.model.ProcessSpec;
import scheduler.model.Scenario;

/**
 * Non-preemptive Shortest Job First (DES-03 §4.2, FR-ENG-02): at each decision instant the ready process with the
 * smallest (burst, arrival, input order) runs to completion. A process arriving exactly at the decision instant
 * takes part in the decision. Stateless and safe to call from any thread.
 */
public final class SJFScheduler implements SchedulingAlgorithm {

    @Override
    public AlgorithmType type() {
        return AlgorithmType.SJF;
    }

    @Override
    public ScheduleTrace schedule(Scenario scenario) {
        int n = FCFSScheduler.requireProcesses(scenario);
        Map<String, Integer> inputIndex = new HashMap<>();
        for (int i = 0; i < n; i++) {
            inputIndex.put(scenario.processes().get(i).id(), i);
        }
        Comparator<ProcessSpec> pickOrder = Comparator.comparingInt(ProcessSpec::burstTime)
                .thenComparingInt(ProcessSpec::arrivalTime)
                .thenComparingInt(p -> inputIndex.get(p.id()));
        ArrivalFeed feed = new ArrivalFeed(scenario);
        List<ProcessSpec> ready = new ArrayList<>();
        TraceBuilder trace = new TraceBuilder();
        int t = 0;
        int done = 0;
        feed.admitUpTo(t, p -> arrive(p, ready, pickOrder, trace));
        while (done < n) {
            if (ready.isEmpty()) {
                int next = feed.nextArrivalTime();
                trace.idle(t, next, List.of());
                t = next;
                feed.admitUpTo(t, p -> arrive(p, ready, pickOrder, trace));
            }
            ProcessSpec p = ready.remove(0); // ready is kept sorted in pick order, so the front is the minimum
            trace.dispatchSjf(t, p, tieNote(p, ready), ids(ready));
            int end = trace.processSlice(p.id(), t, p.burstTime());
            feed.admitBefore(end, arrival -> arrive(arrival, ready, pickOrder, trace));
            t = end;
            done++;
            trace.completion(t, p, ids(ready));
            feed.admitUpTo(t, arrival -> arrive(arrival, ready, pickOrder, trace));
            if (done == n) {
                trace.simulationEnd(t, n, ids(ready));
            }
        }
        return trace.build();
    }

    /** DES-03 §6.1: the note names the rule that decided between equal bursts. */
    private static TraceBuilder.TieNote tieNote(ProcessSpec chosen, List<ProcessSpec> others) {
        boolean sameBurstAndArrival = others.stream().anyMatch(o -> o.burstTime() == chosen.burstTime()
                && o.arrivalTime() == chosen.arrivalTime());
        if (sameBurstAndArrival) {
            return TraceBuilder.TieNote.SJF_INPUT_ORDER;
        }
        boolean sameBurstLaterArrival = others.stream().anyMatch(o -> o.burstTime() == chosen.burstTime()
                && o.arrivalTime() > chosen.arrivalTime());
        return sameBurstLaterArrival ? TraceBuilder.TieNote.SJF_EARLIER_ARRIVAL : TraceBuilder.TieNote.NONE;
    }

    /** Inserts in pick order, so the snapshot lists "next pick first" (DES-03 §7). */
    private static void arrive(ProcessSpec p, List<ProcessSpec> ready, Comparator<ProcessSpec> pickOrder,
                               TraceBuilder trace) {
        int position = 0;
        while (position < ready.size() && pickOrder.compare(ready.get(position), p) <= 0) {
            position++;
        }
        ready.add(position, p);
        trace.arrival(p, ids(ready));
    }

    private static List<String> ids(List<ProcessSpec> ready) {
        List<String> ids = new ArrayList<>(ready.size());
        for (ProcessSpec p : ready) {
            ids.add(p.id());
        }
        return ids;
    }
}
