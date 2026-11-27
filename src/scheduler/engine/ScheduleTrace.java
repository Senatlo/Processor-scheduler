package scheduler.engine;

import java.util.List;
import java.util.Objects;

import scheduler.model.ExecutionSlice;
import scheduler.model.ReadyQueueSnapshot;
import scheduler.model.SimulationEvent;

/** The immutable output of one scheduling call: slices, events and ready-queue snapshots (DES-02 §3.2). */
public record ScheduleTrace(List<ExecutionSlice> slices, List<SimulationEvent> events,
                            List<ReadyQueueSnapshot> queueSnapshots) {

    public ScheduleTrace {
        slices = List.copyOf(Objects.requireNonNull(slices, "slices"));
        events = List.copyOf(Objects.requireNonNull(events, "events"));
        queueSnapshots = List.copyOf(Objects.requireNonNull(queueSnapshots, "queueSnapshots"));
    }
}
