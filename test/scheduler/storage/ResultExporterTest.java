package scheduler.storage;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Locale;

import scheduler.engine.ComparisonService;
import scheduler.engine.Fixtures;
import scheduler.engine.SchedulerEngine;
import scheduler.model.AlgorithmType;
import scheduler.model.ComparisonResult;
import scheduler.model.Scenario;
import scheduler.model.SimulationResult;
import scheduler.testing.Check;
import scheduler.testing.TestSuite;

/** Literal export oracles from DES-05 section 4 and QA-02 TC-RPT-01 through 04. */
public final class ResultExporterTest implements TestSuite {
    private static final OffsetDateTime AT = OffsetDateTime.parse("2026-10-16T19:30:00+03:00");
    private static final String RESULTS = """
            # cpu-scheduling-simulator results
            # format_version=1
            # scenario_name=Textbook example
            # algorithm=RR
            # quantum=2
            # observation_window=0..10
            # generated_at=2026-10-16T19:30:00+03:00
            process_id,arrival_time,burst_time,first_start_time,completion_time,turnaround_time,waiting_time,response_time
            P1,0,6,0,10,10,4,0
            P2,1,3,2,8,7,4,1
            P3,2,1,4,5,3,2,2

            metric,value
            process_count,3
            makespan,10
            busy_time,10
            idle_time,0
            total_turnaround_time,20
            total_waiting_time,10
            total_response_time,3
            average_turnaround_time,6.6667
            average_waiting_time,3.3333
            average_response_time,1.0000
            cpu_utilization_percent,100.0000
            throughput_processes_per_time_unit,0.3000

            slice_kind,process_id,start_time,end_time,length
            PROCESS,P1,0,2,2
            PROCESS,P2,2,4,2
            PROCESS,P3,4,5,1
            PROCESS,P1,5,7,2
            PROCESS,P2,7,8,1
            PROCESS,P1,8,10,2
            """.replace("\n", "\r\n");
    private static final String COMPARISON = """
            # cpu-scheduling-simulator comparison
            # format_version=1
            # scenario_name=Textbook example
            # quantum=2
            # observation_window=0..10
            # generated_at=2026-10-16T19:30:00+03:00
            algorithm,average_waiting_time,average_turnaround_time,average_response_time,cpu_utilization_percent,throughput_processes_per_time_unit,makespan,dispatch_count,total_waiting_time,total_turnaround_time,total_response_time
            FCFS,4.0000,7.3333,4.0000,100.0000,0.3000,10,3,12,22,12
            SJF,3.3333,6.6667,3.3333,100.0000,0.3000,10,3,10,20,10
            RR,3.3333,6.6667,1.0000,100.0000,0.3000,10,6,10,20,3

            process_id,arrival_time,burst_time,waiting_fcfs,waiting_sjf,waiting_rr,turnaround_fcfs,turnaround_sjf,turnaround_rr,response_fcfs,response_sjf,response_rr
            P1,0,6,0,0,4,6,6,10,0,0,0
            P2,1,3,5,6,4,8,9,7,5,6,1
            P3,2,1,7,4,2,8,5,3,7,4,2
            """.replace("\n", "\r\n");
    private static final String EVENTS = """
            CPU Scheduling Simulator - Event Log
            Scenario : Textbook example
            Algorithm: Round Robin (quantum 2)
            Generated: 2026-10-16T19:30:00+03:00
            Processes: P1 (arrival 0, burst 6); P2 (arrival 1, burst 3); P3 (arrival 2, burst 1)

            [t=0]
              ARRIVAL         P1 arrives (burst 6) and joins the ready queue.
              DISPATCH        CPU dispatches P1 from the front of the ready queue for up to 2 time units (remaining 6).
              Ready queue: (empty)
            [t=1]
              ARRIVAL         P2 arrives (burst 3) and joins the ready queue.
              Ready queue: P2
            [t=2]
              QUANTUM_EXPIRED P1 used its full quantum of 2; 4 time units remain.
              ARRIVAL         P3 arrives (burst 1) and joins the ready queue.
              REQUEUE         P1 moves to the back of the ready queue.
              DISPATCH        CPU dispatches P2 from the front of the ready queue for up to 2 time units (remaining 3).
              Ready queue: P3, P1
            [t=4]
              QUANTUM_EXPIRED P2 used its full quantum of 2; 1 time unit remains.
              REQUEUE         P2 moves to the back of the ready queue.
              DISPATCH        CPU dispatches P3 from the front of the ready queue for up to 2 time units (remaining 1).
              Ready queue: P1, P2
            [t=5]
              COMPLETION      P3 completes (turnaround 3, waiting 2).
              DISPATCH        CPU dispatches P1 from the front of the ready queue for up to 2 time units (remaining 4).
              Ready queue: P2
            [t=7]
              QUANTUM_EXPIRED P1 used its full quantum of 2; 2 time units remain.
              REQUEUE         P1 moves to the back of the ready queue.
              DISPATCH        CPU dispatches P2 from the front of the ready queue for up to 2 time units (remaining 1).
              Ready queue: P1
            [t=8]
              COMPLETION      P2 completes (turnaround 7, waiting 4).
              DISPATCH        CPU dispatches P1 from the front of the ready queue for up to 2 time units (remaining 2).
              Ready queue: (empty)
            [t=10]
              COMPLETION      P1 completes (turnaround 10, waiting 4).
              SIMULATION_END  All 3 processes have completed. Makespan 10.
              Ready queue: (empty)

            Summary: average waiting 3.33, average turnaround 6.67, average response 1.00, CPU utilization 100.00 %, throughput 0.300 processes/unit, makespan 10 (observation window 0..10).
            """.replace("\n", "\r\n");

    @Override public String name() { return "ResultExporterTest"; }

    @Override public List<Test> tests() {
        return List.of(new Test("TC-RPT-01 exact F-01 RR CSV bytes", () ->
                Check.equal(RESULTS, new ResultExporter().resultsCsv(simulation(), AT), "results")),
                new Test("TC-RPT-02 exact F-01 RR event log", () ->
                        Check.equal(EVENTS, new ResultExporter().eventLogText(simulation(), AT), "events")),
                new Test("TC-RPT-03 exact F-01 comparison CSV bytes", () ->
                        Check.equal(COMPARISON, new ResultExporter().comparisonCsv(comparison(), AT), "comparison")),
                new Test("TC-RPT-04 Arabic locales preserve literal report bytes", ResultExporterTest::locales));
    }

    private static Scenario scenario() {
        return new Scenario("Textbook example", Fixtures.f01(2).processes(), 2);
    }

    private static SimulationResult simulation() {
        return new SchedulerEngine().simulate(scenario(), AlgorithmType.RR);
    }

    private static ComparisonResult comparison() {
        return new ComparisonService(new SchedulerEngine()).compare(scenario());
    }

    private static void locales() {
        Locale original = Locale.getDefault();
        try {
            for (String tag : List.of("ar-SA", "ar-EG")) {
                Locale.setDefault(Locale.forLanguageTag(tag));
                ResultExporter exporter = new ResultExporter();
                Check.equal(RESULTS, exporter.resultsCsv(simulation(), AT), tag + " results");
                Check.equal(COMPARISON, exporter.comparisonCsv(comparison(), AT), tag + " comparison");
            }
        } finally {
            Locale.setDefault(original);
        }
    }
}
