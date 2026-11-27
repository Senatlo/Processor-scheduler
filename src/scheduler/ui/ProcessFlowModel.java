package scheduler.ui;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import scheduler.model.AlgorithmType;
import scheduler.model.EventType;
import scheduler.model.ProcessMetrics;
import scheduler.model.ProcessSpec;
import scheduler.model.ProcessState;
import scheduler.model.ProcessStatus;
import scheduler.model.SimulationEvent;
import scheduler.model.SimulationResult;
import scheduler.model.TimelineSnapshot;

/** Immutable presentation of an existing snapshot and its real transfer events (DES-04 section 4.2.1). */
public record ProcessFlowModel(int time, List<ProcessStatus> arrivals, List<ProcessStatus> ready,
                               List<ProcessStatus> cpu, List<ProcessStatus> completed, String cpuLabel,
                               List<Transfer> transfers, boolean roundRobin) {
    /** Presentation stations, not an additional process-state machine. */
    public enum Station { ARRIVALS, READY, CPU, COMPLETED }

    /** One trace event drawn as a travelling marker. */
    public record Transfer(String processId, Station from, Station to, EventType eventType, String message) {
        public Transfer {
            Objects.requireNonNull(processId, "processId");
            Objects.requireNonNull(from, "from");
            Objects.requireNonNull(to, "to");
            Objects.requireNonNull(eventType, "eventType");
            Objects.requireNonNull(message, "message");
        }
    }

    public ProcessFlowModel {
        arrivals = List.copyOf(arrivals);
        ready = List.copyOf(ready);
        cpu = List.copyOf(cpu);
        completed = List.copyOf(completed);
        transfers = List.copyOf(transfers);
        Objects.requireNonNull(cpuLabel, "cpuLabel");
    }

    /** Derives presentation ordering without running any scheduling algorithm. */
    public static ProcessFlowModel from(SimulationResult result, TimelineSnapshot snapshot) {
        Objects.requireNonNull(result, "result");
        Objects.requireNonNull(snapshot, "snapshot");
        Map<String, ProcessStatus> states = new HashMap<>();
        Map<String, Integer> arrivalsAt = new HashMap<>();
        Map<String, Integer> completedAt = new HashMap<>();
        for (ProcessStatus status : snapshot.processes()) { states.put(status.processId(), status); }
        for (ProcessSpec process : result.scenario().processes()) {
            arrivalsAt.put(process.id(), process.arrivalTime());
        }
        for (ProcessMetrics row : result.processMetrics()) {
            completedAt.put(row.processId(), row.completionTime());
        }
        List<ProcessStatus> arrivals = snapshot.processes().stream()
                .filter(status -> status.state() == ProcessState.NOT_ARRIVED)
                .sorted(Comparator.comparingInt(status -> arrivalsAt.get(status.processId()))).toList();
        List<ProcessStatus> ready = snapshot.readyQueue().stream().map(states::get).toList();
        List<ProcessStatus> cpu = snapshot.processes().stream()
                .filter(status -> status.state() == ProcessState.RUNNING).toList();
        List<ProcessStatus> completed = snapshot.processes().stream()
                .filter(status -> status.state() == ProcessState.COMPLETED)
                .sorted(Comparator.comparingInt(status -> completedAt.get(status.processId()))).toList();
        String cpuLabel = snapshot.finished() ? "Finished" : snapshot.idle() ? "Idle" : "Running";
        return new ProcessFlowModel(snapshot.time(), arrivals, ready, cpu, completed, cpuLabel,
                transfersAt(result.events(), snapshot.time()), result.algorithm() == AlgorithmType.RR);
    }

    private static List<Transfer> transfersAt(List<SimulationEvent> events, int time) {
        int low = 0;
        int high = events.size();
        while (low < high) {
            int middle = (low + high) >>> 1;
            if (events.get(middle).time() < time) { low = middle + 1; } else { high = middle; }
        }
        List<Transfer> transfers = new ArrayList<>();
        for (int i = low; i < events.size() && events.get(i).time() == time; i++) {
            SimulationEvent event = events.get(i);
            Station from;
            Station to;
            switch (event.type()) {
                case ARRIVAL -> { from = Station.ARRIVALS; to = Station.READY; }
                case DISPATCH -> { from = Station.READY; to = Station.CPU; }
                case REQUEUE -> { from = Station.CPU; to = Station.READY; }
                case COMPLETION -> { from = Station.CPU; to = Station.COMPLETED; }
                default -> { continue; }
            }
            transfers.add(new Transfer(event.processId(), from, to, event.type(), event.message()));
        }
        return List.copyOf(transfers);
    }

    public List<ProcessStatus> at(Station station) {
        return switch (station) {
            case ARRIVALS -> arrivals;
            case READY -> ready;
            case CPU -> cpu;
            case COMPLETED -> completed;
        };
    }
}
