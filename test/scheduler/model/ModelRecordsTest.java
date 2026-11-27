package scheduler.model;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import scheduler.testing.Check;
import scheduler.testing.TestSuite;

/**
 * QA-02 §5.7: the DES-02 §2.2 invariants, defensive copies and label forms of the domain model. Data comes from
 * the QA-02 §4 hand calculations (F-01 and F-02).
 */
public final class ModelRecordsTest implements TestSuite {

    private static final ProcessSpec P1 = new ProcessSpec("P1", 0, 6);
    private static final ProcessSpec P2 = new ProcessSpec("P2", 1, 3);
    private static final ProcessSpec P3 = new ProcessSpec("P3", 2, 1);
    private static final Class<IllegalArgumentException> IAE = IllegalArgumentException.class;

    @Override
    public String name() {
        return "ModelRecordsTest";
    }

    @Override
    public List<Test> tests() {
        return List.of(
                new Test("UNIT model: ProcessSpec enforces the Limits rules", ModelRecordsTest::processSpec),
                new Test("UNIT model: Scenario copies its list and checks name, size, uniqueness and quantum",
                        ModelRecordsTest::scenario),
                new Test("UNIT model: Limits predicates follow SRS section 3.4 and count name code points",
                        ModelRecordsTest::limits),
                new Test("UNIT model: AlgorithmType label forms follow DES-02 section 2.3", ModelRecordsTest::labels),
                new Test("UNIT model: ProcessState labels", ModelRecordsTest::processStateLabels),
                new Test("UNIT model: ExecutionSlice and SimulationEvent invariants",
                        ModelRecordsTest::slicesAndEvents),
                new Test("UNIT model: ReadyQueueSnapshot copies and checks its list", ModelRecordsTest::queueSnapshot),
                new Test("UNIT model: ProcessMetrics checks the DES-03 section 5.1 formulas",
                        ModelRecordsTest::processMetrics),
                new Test("UNIT model: SummaryMetrics derives and checks the DES-03 section 5.2 values",
                        ModelRecordsTest::summaryMetrics),
                new Test("UNIT model: SimulationResult copies lists and matches metric rows to the scenario",
                        ModelRecordsTest::simulationResult),
                new Test("UNIT model: ComparisonResult iterates FCFS, SJF, RR on one scenario instance",
                        ModelRecordsTest::comparisonResult),
                new Test("UNIT model: ProcessStatus and TimelineSnapshot invariants", ModelRecordsTest::snapshots),
                new Test("UNIT model: ValidationError and ValidationResult invariants", ModelRecordsTest::validation));
    }

    private static void processSpec() {
        Check.equal("P1", P1.id(), "id");
        Check.throwsType(IAE, () -> new ProcessSpec("P 1", 0, 1), "an invalid ID");
        Check.throwsType(NullPointerException.class, () -> new ProcessSpec(null, 0, 1),
                "a null ID (DES-02 section 1)");
        Check.throwsType(IAE, () -> new ProcessSpec("P1", -1, 1), "arrival -1");
        Check.throwsType(IAE, () -> new ProcessSpec("P1", 10001, 1), "arrival 10001");
        Check.throwsType(IAE, () -> new ProcessSpec("P1", 0, 0), "burst 0");
        Check.throwsType(IAE, () -> new ProcessSpec("P1", 0, 1001), "burst 1001");
    }

    private static void scenario() {
        List<ProcessSpec> source = new ArrayList<>(List.of(P1, P2, P3));
        Scenario scenario = new Scenario("Textbook example", source, 2);
        source.clear();
        Check.equal(List.of(P1, P2, P3), scenario.processes(), "the scenario keeps its own copy");
        Check.unmodifiable(scenario.processes(), "processes");
        Check.equal(new Scenario("Untitled", List.of(), 2), Scenario.empty(), "Scenario.empty()");
        Check.throwsType(IAE, () -> new Scenario("x", List.of(P1, new ProcessSpec("p1", 3, 3)), 2),
                "IDs differing only in case");
        List<ProcessSpec> tooMany = new ArrayList<>();
        for (int k = 1; k <= 101; k++) {
            tooMany.add(new ProcessSpec("P" + k, 0, 1));
        }
        Check.throwsType(IAE, () -> new Scenario("x", tooMany, 2), "101 processes");
        Check.throwsType(IAE, () -> new Scenario("x", List.of(), 0), "quantum 0");
        Check.throwsType(IAE, () -> new Scenario("x", List.of(), 1001), "quantum 1001");
        Check.throwsType(IAE, () -> new Scenario("", List.of(), 2), "an empty name");
        Check.throwsType(IAE, () -> new Scenario("a\tb", List.of(), 2), "a name with a tab");
        Check.throwsType(IAE, () -> new Scenario("a".repeat(61), List.of(), 2), "a 61-character name");
    }

    private static void limits() {
        Check.isTrue(Limits.isValidId("ABCDEFGHIJKLMNOP"), "a 16-character ID");
        Check.isFalse(Limits.isValidId("ABCDEFGHIJKLMNOPQ"), "a 17-character ID");
        Check.isFalse(Limits.isValidId("Ω1"), "a non-ASCII letter");
        String smile = "😀";
        Check.isTrue(Limits.isValidName(smile.repeat(60)), "60 code points stored as 120 chars");
        Check.isFalse(Limits.isValidName(smile.repeat(61)), "61 code points");
        Check.isFalse(Limits.isValidName("a\u0085b"), "a C1 control character");
        Check.isTrue(Limits.isValidArrival(0) && Limits.isValidArrival(10000), "arrival bounds");
        Check.isFalse(Limits.isValidArrival(-1) || Limits.isValidArrival(10001), "arrival outside bounds");
        Check.isTrue(Limits.isValidBurst(1) && Limits.isValidBurst(1000), "burst bounds");
        Check.isFalse(Limits.isValidBurst(0) || Limits.isValidBurst(1001), "burst outside bounds");
        Check.isTrue(Limits.isValidQuantum(1) && Limits.isValidQuantum(1000), "quantum bounds");
        Check.isFalse(Limits.isValidQuantum(0) || Limits.isValidQuantum(1001), "quantum outside bounds");
    }

    private static void labels() {
        Check.equal(List.of(AlgorithmType.FCFS, AlgorithmType.SJF, AlgorithmType.RR), List.of(AlgorithmType.values()),
                "declaration order");
        Check.equal("FCFS", AlgorithmType.FCFS.code(), "FCFS code");
        Check.equal("First Come, First Served (FCFS)", AlgorithmType.FCFS.displayName(), "FCFS display name");
        Check.equal("Shortest Job First (SJF, non-preemptive)", AlgorithmType.SJF.displayName(), "SJF display name");
        Check.equal("Round Robin", AlgorithmType.RR.displayName(), "RR display name");
        Check.equal("RR (q=2)", AlgorithmType.RR.tableLabel(2), "RR table label");
        Check.equal("Round Robin (q=2)", AlgorithmType.RR.showingLabel(2), "RR Showing line");
        Check.equal("Round Robin (quantum 2)", AlgorithmType.RR.eventLogLabel(2), "RR event-log header");
        Check.equal("FCFS", AlgorithmType.FCFS.tableLabel(2), "FCFS table label");
        Check.equal("First Come, First Served (FCFS)", AlgorithmType.FCFS.showingLabel(2), "FCFS Showing line");
        Check.equal("First Come, First Served (FCFS)", AlgorithmType.FCFS.eventLogLabel(2), "FCFS event-log header");
    }

    private static void processStateLabels() {
        Check.equal(List.of("Not Arrived", "Ready", "Running", "Completed"),
                List.of(ProcessState.NOT_ARRIVED.label(), ProcessState.READY.label(), ProcessState.RUNNING.label(),
                        ProcessState.COMPLETED.label()), "labels");
    }

    private static void slicesAndEvents() {
        ExecutionSlice run = ExecutionSlice.process("P1", 0, 2);
        Check.equal(2, run.length(), "length");
        Check.equal(SliceKind.PROCESS, run.kind(), "kind");
        Check.equal(null, ExecutionSlice.idle(0, 2).processId(), "an idle slice has no process");
        Check.throwsType(IAE, () -> ExecutionSlice.process("P1", 2, 2), "an empty interval");
        Check.throwsType(IAE, () -> ExecutionSlice.process("P1", -1, 2), "a negative start");
        Check.throwsType(IAE, () -> new ExecutionSlice(SliceKind.PROCESS, null, 0, 1), "a PROCESS slice without ID");
        Check.throwsType(IAE, () -> new ExecutionSlice(SliceKind.IDLE, "P1", 0, 1), "an IDLE slice with an ID");
        Check.throwsType(IAE, () -> ExecutionSlice.process("P 1", 0, 1), "an invalid ID");

        SimulationEvent end = new SimulationEvent(9, 10, EventType.SIMULATION_END, null,
                "All 3 processes have completed. Makespan 10.");
        Check.equal(EventType.SIMULATION_END, end.type(), "type");
        Check.throwsType(IAE, () -> new SimulationEvent(0, 0, EventType.ARRIVAL, null, "m"), "ARRIVAL without ID");
        Check.throwsType(IAE, () -> new SimulationEvent(0, 0, EventType.CPU_IDLE, "P1", "m"), "CPU_IDLE with an ID");
        Check.throwsType(IAE, () -> new SimulationEvent(0, 0, EventType.ARRIVAL, "P1", "  "), "a blank message");
        Check.throwsType(IAE, () -> new SimulationEvent(-1, 0, EventType.ARRIVAL, "P1", "m"), "sequence -1");
    }

    private static void queueSnapshot() {
        List<String> source = new ArrayList<>(List.of("P3", "P1"));
        ReadyQueueSnapshot snapshot = new ReadyQueueSnapshot(2, source);
        source.clear();
        Check.equal(List.of("P3", "P1"), snapshot.processIds(), "the snapshot keeps its own copy");
        Check.unmodifiable(snapshot.processIds(), "processIds");
        Check.throwsType(IAE, () -> new ReadyQueueSnapshot(-1, List.of()), "time -1");
        Check.throwsType(IAE, () -> new ReadyQueueSnapshot(0, List.of("P 1")), "an invalid queued ID");
    }

    private static void processMetrics() {
        // QA-02 §4.3, F-01 RR q=2 rows.
        Check.equal(4, metrics("P1", 0, 6, 0, 10, 10, 4, 0).waitingTime(), "P1 waiting");
        Check.equal(1, metrics("P2", 1, 3, 2, 8, 7, 4, 1).responseTime(), "P2 response");
        Check.equal(3, metrics("P3", 2, 1, 4, 5, 3, 2, 2).turnaroundTime(), "P3 turnaround");
        Check.throwsType(IAE, () -> metrics("P1", 0, 6, 0, 10, 11, 5, 0), "T is not C - A");
        Check.throwsType(IAE, () -> metrics("P1", 0, 6, 0, 10, 10, 5, 0), "W is not T - B");
        Check.throwsType(IAE, () -> metrics("P1", 0, 6, 0, 10, 10, 4, 1), "R is not S - A");
        Check.throwsType(IAE, () -> metrics("P1", 0, 6, 5, 10, 10, 4, 5), "R greater than W");
    }

    private static void summaryMetrics() {
        // QA-02 §4.1 (F-01 FCFS) and §4.6 (F-02).
        SummaryMetrics fcfs = SummaryMetrics.of(3, 10, 10, 3, 22, 12, 12);
        Check.equal(0, fcfs.idleTime(), "F-01 idle time");
        Check.equal(4.0, fcfs.averageWaiting(), "F-01 average waiting");
        Check.equal(7.333333333333333, fcfs.averageTurnaround(), "F-01 average turnaround (22/3)");
        Check.equal(100.0, fcfs.cpuUtilizationPercent(), "F-01 utilisation");
        Check.equal(0.3, fcfs.throughput(), "F-01 throughput");
        SummaryMetrics idle = SummaryMetrics.of(2, 10, 5, 2, 5, 0, 0);
        Check.equal(5, idle.idleTime(), "F-02 idle time");
        Check.equal(50.0, idle.cpuUtilizationPercent(), "F-02 utilisation");
        Check.equal(0.2, idle.throughput(), "F-02 throughput");
        Check.throwsType(IAE, () -> new SummaryMetrics(3, 10, 10, 0, 3, 22, 12, 12, 7.0, 4.0, 4.0, 100.0, 0.3),
                "an average that does not follow its formula");
        Check.throwsType(IAE, () -> SummaryMetrics.of(3, 10, 11, 3, 22, 12, 12), "busy time above makespan");
        Check.throwsType(IAE, () -> SummaryMetrics.of(3, 10, 10, 2, 22, 12, 12), "fewer dispatches than processes");
        Check.throwsType(IAE, () -> SummaryMetrics.of(3, 10, 10, 3, 22, 12, 13), "total response above waiting");
    }

    private static void simulationResult() {
        Scenario f01 = new Scenario("F-01", List.of(P1, P2, P3), 2);
        List<ExecutionSlice> slices = new ArrayList<>(f01FcfsSlices());
        SimulationResult result = new SimulationResult(f01, AlgorithmType.FCFS, slices, f01FcfsEvents(),
                f01FcfsSnapshots(), f01FcfsMetrics(), SummaryMetrics.of(3, 10, 10, 3, 22, 12, 12));
        slices.clear();
        Check.equal(3, result.slices().size(), "the result keeps its own slice list");
        Check.equal(2, result.quantum(), "quantum");
        Check.equal(10, result.makespan(), "makespan");
        Check.unmodifiable(result.slices(), "slices");
        Check.unmodifiable(result.events(), "events");
        Check.unmodifiable(result.queueSnapshots(), "queue snapshots");
        Check.unmodifiable(result.processMetrics(), "process metrics");
        List<ProcessMetrics> wrongOrder = List.of(f01FcfsMetrics().get(1), f01FcfsMetrics().get(0),
                f01FcfsMetrics().get(2));
        Check.throwsType(IAE, () -> new SimulationResult(f01, AlgorithmType.FCFS, f01FcfsSlices(), f01FcfsEvents(),
                f01FcfsSnapshots(), wrongOrder, SummaryMetrics.of(3, 10, 10, 3, 22, 12, 12)),
                "metric rows out of input order");
        Check.throwsType(IAE, () -> new SimulationResult(Scenario.empty(), AlgorithmType.FCFS, List.of(), List.of(),
                List.of(), List.of(), SummaryMetrics.of(3, 10, 10, 3, 22, 12, 12)), "an empty scenario");
    }

    private static void comparisonResult() {
        Scenario f01 = new Scenario("F-01", List.of(P1, P2, P3), 2);
        SimulationResult fcfs = fcfs(f01);
        // The record checks structure only, so the SJF and RR results carry the QA-02 §4.2/§4.3 slices and
        // metrics without their event lists.
        SimulationResult sjf = new SimulationResult(f01, AlgorithmType.SJF,
                List.of(ExecutionSlice.process("P1", 0, 6), ExecutionSlice.process("P3", 6, 7),
                        ExecutionSlice.process("P2", 7, 10)), List.of(), List.of(),
                List.of(metrics("P1", 0, 6, 0, 6, 6, 0, 0), metrics("P2", 1, 3, 7, 10, 9, 6, 6),
                        metrics("P3", 2, 1, 6, 7, 5, 4, 4)), SummaryMetrics.of(3, 10, 10, 3, 20, 10, 10));
        SimulationResult rr = rr(f01);
        Map<AlgorithmType, SimulationResult> map = new LinkedHashMap<>();
        map.put(AlgorithmType.RR, rr);
        map.put(AlgorithmType.SJF, sjf);
        map.put(AlgorithmType.FCFS, fcfs);
        ComparisonResult comparison = new ComparisonResult(f01, map);
        Check.equal(List.of(AlgorithmType.FCFS, AlgorithmType.SJF, AlgorithmType.RR),
                List.copyOf(comparison.results().keySet()), "iteration order");
        Check.unmodifiable(comparison.results(), "results");
        Check.same(f01, comparison.results().get(AlgorithmType.RR).scenario(), "the shared scenario instance");
        Check.throwsType(IAE, () -> new ComparisonResult(f01, Map.of(AlgorithmType.FCFS, fcfs, AlgorithmType.SJF, sjf)),
                "a missing algorithm");
        Scenario equalCopy = new Scenario("F-01", List.of(P1, P2, P3), 2);
        Map<AlgorithmType, SimulationResult> otherInstance = new LinkedHashMap<>(map);
        otherInstance.put(AlgorithmType.RR, rr(equalCopy));
        Check.throwsType(IAE, () -> new ComparisonResult(f01, otherInstance), "an equal but different scenario");
        Map<AlgorithmType, SimulationResult> mislabelled = new LinkedHashMap<>(map);
        mislabelled.put(AlgorithmType.RR, sjf);
        Check.throwsType(IAE, () -> new ComparisonResult(f01, mislabelled), "a result under the wrong key");
    }

    private static void snapshots() {
        Check.equal(0, new ProcessStatus("P3", ProcessState.COMPLETED, 0).remaining(), "a completed process");
        Check.throwsType(IAE, () -> new ProcessStatus("P3", ProcessState.COMPLETED, 1), "completed with work left");
        Check.throwsType(IAE, () -> new ProcessStatus("P1", ProcessState.READY, 0), "ready with nothing left");
        Check.throwsType(IAE, () -> new ProcessStatus("P1", ProcessState.READY, -1), "negative remaining");
        Check.throwsType(IAE, () -> new ProcessStatus("P1", ProcessState.RUNNING, 1001), "remaining above 1000");

        // QA-02 §4.3, F-01 RR q=2 at t = 2 and t = 10.
        List<ProcessStatus> atTwo = List.of(new ProcessStatus("P1", ProcessState.READY, 4),
                new ProcessStatus("P2", ProcessState.RUNNING, 3), new ProcessStatus("P3", ProcessState.READY, 1));
        TimelineSnapshot two = new TimelineSnapshot(2, 10, "P2", false, false, atTwo, List.of("P3", "P1"), 7);
        Check.equal(List.of("P3", "P1"), two.readyQueue(), "queue at t=2");
        Check.unmodifiable(two.processes(), "process states");
        Check.unmodifiable(two.readyQueue(), "ready queue");
        List<ProcessStatus> done = List.of(new ProcessStatus("P1", ProcessState.COMPLETED, 0),
                new ProcessStatus("P2", ProcessState.COMPLETED, 0), new ProcessStatus("P3", ProcessState.COMPLETED, 0));
        Check.isTrue(new TimelineSnapshot(10, 10, null, false, true, done, List.of(), 19).finished(), "t=10 finished");
        Check.throwsType(IAE, () -> new TimelineSnapshot(2, 10, "P2", true, false, atTwo, List.of(), 7),
                "running and idle at once");
        Check.throwsType(IAE, () -> new TimelineSnapshot(2, 10, null, false, false, atTwo, List.of(), 7),
                "neither running, idle nor finished");
        Check.throwsType(IAE, () -> new TimelineSnapshot(5, 10, null, false, true, done, List.of(), 12),
                "finished before Cmax");
        Check.throwsType(IAE, () -> new TimelineSnapshot(10, 10, "P1", false, false, done, List.of(), 19),
                "not finished at Cmax");
        Check.throwsType(IAE, () -> new TimelineSnapshot(11, 10, null, false, true, done, List.of(), 19),
                "time after Cmax");
    }

    private static void validation() {
        ValidationError error = new ValidationError(ValidationError.FIELD_PROCESS_ID, 0, "Process ID is required.");
        Check.throwsType(IAE, () -> new ValidationError("id", 0, "m"), "an unknown field");
        Check.throwsType(IAE, () -> new ValidationError(ValidationError.FIELD_NAME, -1, "m"), "line -1");
        Check.throwsType(IAE, () -> new ValidationError(ValidationError.FIELD_NAME, 0, " "), "a blank message");

        ValidationResult<Integer> accepted = ValidationResult.success(7);
        Check.isTrue(accepted.ok(), "success is ok");
        Check.equal(7, accepted.value(), "success value");
        List<ValidationError> errors = new ArrayList<>(List.of(error));
        ValidationResult<Integer> rejected = ValidationResult.failure(errors);
        errors.clear();
        Check.isFalse(rejected.ok(), "failure is not ok");
        Check.equal(List.of(error), rejected.errors(), "the failure keeps its own error list");
        Check.unmodifiable(rejected.errors(), "errors");
        Check.throwsType(IAE, () -> new ValidationResult<>(7, List.of(error)), "a value and errors");
        Check.throwsType(IAE, () -> new ValidationResult<Integer>(null, List.of()), "neither a value nor errors");
    }

    // ----- QA-02 §4.1 F-01 FCFS data -----

    private static SimulationResult fcfs(Scenario scenario) {
        return new SimulationResult(scenario, AlgorithmType.FCFS, f01FcfsSlices(), f01FcfsEvents(), f01FcfsSnapshots(),
                f01FcfsMetrics(), SummaryMetrics.of(3, 10, 10, 3, 22, 12, 12));
    }

    private static SimulationResult rr(Scenario scenario) {
        return new SimulationResult(scenario, AlgorithmType.RR,
                List.of(ExecutionSlice.process("P1", 0, 2), ExecutionSlice.process("P2", 2, 4),
                        ExecutionSlice.process("P3", 4, 5), ExecutionSlice.process("P1", 5, 7),
                        ExecutionSlice.process("P2", 7, 8), ExecutionSlice.process("P1", 8, 10)), List.of(), List.of(),
                List.of(metrics("P1", 0, 6, 0, 10, 10, 4, 0), metrics("P2", 1, 3, 2, 8, 7, 4, 1),
                        metrics("P3", 2, 1, 4, 5, 3, 2, 2)), SummaryMetrics.of(3, 10, 10, 6, 20, 10, 3));
    }

    private static List<ExecutionSlice> f01FcfsSlices() {
        return List.of(ExecutionSlice.process("P1", 0, 6), ExecutionSlice.process("P2", 6, 9),
                ExecutionSlice.process("P3", 9, 10));
    }

    private static List<SimulationEvent> f01FcfsEvents() {
        return List.of(
                new SimulationEvent(0, 0, EventType.ARRIVAL, "P1", "P1 arrives (burst 6) and joins the ready queue."),
                new SimulationEvent(1, 0, EventType.DISPATCH, "P1",
                        "CPU dispatches P1: FCFS selects the earliest-arriving ready process (arrival 0)."),
                new SimulationEvent(2, 1, EventType.ARRIVAL, "P2", "P2 arrives (burst 3) and joins the ready queue."),
                new SimulationEvent(3, 2, EventType.ARRIVAL, "P3", "P3 arrives (burst 1) and joins the ready queue."),
                new SimulationEvent(4, 6, EventType.COMPLETION, "P1", "P1 completes (turnaround 6, waiting 0)."),
                new SimulationEvent(5, 6, EventType.DISPATCH, "P2",
                        "CPU dispatches P2: FCFS selects the earliest-arriving ready process (arrival 1)."),
                new SimulationEvent(6, 9, EventType.COMPLETION, "P2", "P2 completes (turnaround 8, waiting 5)."),
                new SimulationEvent(7, 9, EventType.DISPATCH, "P3",
                        "CPU dispatches P3: FCFS selects the earliest-arriving ready process (arrival 2)."),
                new SimulationEvent(8, 10, EventType.COMPLETION, "P3", "P3 completes (turnaround 8, waiting 7)."),
                new SimulationEvent(9, 10, EventType.SIMULATION_END, null,
                        "All 3 processes have completed. Makespan 10."));
    }

    private static List<ReadyQueueSnapshot> f01FcfsSnapshots() {
        return List.of(new ReadyQueueSnapshot(0, List.of()), new ReadyQueueSnapshot(1, List.of("P2")),
                new ReadyQueueSnapshot(2, List.of("P2", "P3")), new ReadyQueueSnapshot(6, List.of("P3")),
                new ReadyQueueSnapshot(9, List.of()), new ReadyQueueSnapshot(10, List.of()));
    }

    private static List<ProcessMetrics> f01FcfsMetrics() {
        return List.of(metrics("P1", 0, 6, 0, 6, 6, 0, 0), metrics("P2", 1, 3, 6, 9, 8, 5, 5),
                metrics("P3", 2, 1, 9, 10, 8, 7, 7));
    }

    private static ProcessMetrics metrics(String id, int a, int b, int s, int c, int t, int w, int r) {
        return new ProcessMetrics(id, a, b, s, c, t, w, r);
    }
}
