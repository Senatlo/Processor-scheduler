package scheduler.engine;

import java.util.ArrayList;
import java.util.List;

import scheduler.model.EventType;
import scheduler.model.ExecutionSlice;
import scheduler.model.ReadyQueueSnapshot;
import scheduler.model.SimulationEvent;
import scheduler.model.ValidationError;
import scheduler.testing.Check;
import scheduler.testing.TestSuite;

/** QA-02 §5.7: the A5 engine contracts copy their data and carry their errors. */
public final class EngineContractsTest implements TestSuite {

    @Override
    public String name() {
        return "EngineContractsTest";
    }

    @Override
    public List<Test> tests() {
        return List.of(
                new Test("UNIT engine contracts: ScheduleTrace copies and protects its lists",
                        EngineContractsTest::traceCopies),
                new Test("UNIT engine contracts: InvalidScenarioException exposes its errors",
                        EngineContractsTest::invalidScenario),
                new Test("UNIT engine contracts: TraceInvariantException names the violated invariants",
                        EngineContractsTest::traceInvariant));
    }

    private static void traceCopies() {
        List<ExecutionSlice> slices = new ArrayList<>(List.of(ExecutionSlice.process("P1", 0, 6)));
        List<SimulationEvent> events = new ArrayList<>(List.of(
                new SimulationEvent(0, 0, EventType.ARRIVAL, "P1", "P1 arrives (burst 6) and joins the ready queue.")));
        List<ReadyQueueSnapshot> snapshots = new ArrayList<>(List.of(new ReadyQueueSnapshot(0, List.of())));
        ScheduleTrace trace = new ScheduleTrace(slices, events, snapshots);
        slices.clear();
        events.clear();
        snapshots.clear();
        Check.equal(1, trace.slices().size(), "slices are copied");
        Check.equal(1, trace.events().size(), "events are copied");
        Check.equal(1, trace.queueSnapshots().size(), "snapshots are copied");
        Check.unmodifiable(trace.slices(), "slices");
        Check.unmodifiable(trace.events(), "events");
        Check.unmodifiable(trace.queueSnapshots(), "snapshots");
    }

    private static void invalidScenario() {
        ValidationError error = new ValidationError(ValidationError.FIELD_PROCESSES, 0,
                "Add at least one process before running a simulation.");
        InvalidScenarioException exception = new InvalidScenarioException(List.of(error));
        Check.equal(List.of(error), exception.errors(), "errors");
        Check.equal("Add at least one process before running a simulation.", exception.getMessage(), "message");
        Check.unmodifiable(exception.errors(), "errors");
        Check.throwsType(IllegalArgumentException.class, () -> new InvalidScenarioException(List.of()),
                "an empty error list");
    }

    private static void traceInvariant() {
        TraceInvariantException exception = new TraceInvariantException(List.of("I1 slices overlap", "I6 idle"));
        Check.equal(List.of("I1 slices overlap", "I6 idle"), exception.violations(), "violations");
        Check.equal("Trace invariant violated: I1 slices overlap; I6 idle", exception.getMessage(), "message");
        Check.throwsType(IllegalArgumentException.class, () -> new TraceInvariantException(List.of()),
                "an empty violation list");
    }
}
