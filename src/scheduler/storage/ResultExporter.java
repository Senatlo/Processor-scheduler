package scheduler.storage;

import java.nio.file.Path;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import scheduler.model.AlgorithmType;
import scheduler.model.ComparisonResult;
import scheduler.model.ExecutionSlice;
import scheduler.model.Formats;
import scheduler.model.ProcessMetrics;
import scheduler.model.ProcessSpec;
import scheduler.model.ReadyQueueSnapshot;
import scheduler.model.SimulationEvent;
import scheduler.model.SimulationResult;
import scheduler.model.SummaryMetrics;

/** Pure report builders, with atomic publication (DES-05 section 4). */
public final class ResultExporter {
    private static final String NL = "\r\n";

    public String resultsCsv(SimulationResult result, OffsetDateTime at) {
        StringBuilder out = new StringBuilder();
        line(out, "# cpu-scheduling-simulator results");
        line(out, "# format_version=1");
        line(out, "# scenario_name=" + result.scenario().name());
        line(out, "# algorithm=" + result.algorithm().code());
        if (result.algorithm() == AlgorithmType.RR) {
            line(out, "# quantum=" + result.quantum());
        }
        line(out, "# observation_window=0.." + result.makespan());
        line(out, "# generated_at=" + Formats.timestamp(at));
        line(out, "process_id,arrival_time,burst_time,first_start_time,completion_time,turnaround_time,"
                + "waiting_time,response_time");
        for (ProcessMetrics p : result.processMetrics()) {
            row(out, p.processId(), p.arrivalTime(), p.burstTime(), p.firstStartTime(), p.completionTime(),
                    p.turnaroundTime(), p.waitingTime(), p.responseTime());
        }
        line(out, "");
        line(out, "metric,value");
        SummaryMetrics s = result.summary();
        row(out, "process_count", s.processCount());
        row(out, "makespan", s.makespan());
        row(out, "busy_time", s.busyTime());
        row(out, "idle_time", s.idleTime());
        row(out, "total_turnaround_time", s.totalTurnaround());
        row(out, "total_waiting_time", s.totalWaiting());
        row(out, "total_response_time", s.totalResponse());
        row(out, "average_turnaround_time", Formats.decimal4(s.averageTurnaround()));
        row(out, "average_waiting_time", Formats.decimal4(s.averageWaiting()));
        row(out, "average_response_time", Formats.decimal4(s.averageResponse()));
        row(out, "cpu_utilization_percent", Formats.decimal4(s.cpuUtilizationPercent()));
        row(out, "throughput_processes_per_time_unit", Formats.decimal4(s.throughput()));
        line(out, "");
        line(out, "slice_kind,process_id,start_time,end_time,length");
        for (ExecutionSlice slice : result.slices()) {
            row(out, slice.kind(), slice.processId() == null ? "" : slice.processId(),
                    slice.start(), slice.end(), slice.length());
        }
        return out.toString();
    }

    public String eventLogText(SimulationResult result, OffsetDateTime at) {
        StringBuilder out = new StringBuilder();
        line(out, "CPU Scheduling Simulator - Event Log");
        line(out, "Scenario : " + result.scenario().name());
        line(out, "Algorithm: " + result.algorithm().eventLogLabel(result.quantum()));
        line(out, "Generated: " + Formats.timestamp(at));
        List<String> inputs = new ArrayList<>();
        for (ProcessSpec p : result.scenario().processes()) {
            inputs.add(p.id() + " (arrival " + p.arrivalTime() + ", burst " + p.burstTime() + ")");
        }
        line(out, "Processes: " + String.join("; ", inputs));
        line(out, "");
        int eventIndex = 0;
        for (ReadyQueueSnapshot queue : result.queueSnapshots()) {
            line(out, "[t=" + queue.time() + "]");
            while (eventIndex < result.events().size() && result.events().get(eventIndex).time() == queue.time()) {
                SimulationEvent event = result.events().get(eventIndex++);
                line(out, "  " + String.format(Locale.ROOT, "%-16s", event.type().name()) + event.message());
            }
            line(out, "  Ready queue: " + (queue.processIds().isEmpty() ? "(empty)"
                    : String.join(", ", queue.processIds())));
        }
        SummaryMetrics s = result.summary();
        line(out, "");
        line(out, "Summary: average waiting " + Formats.decimal2(s.averageWaiting())
                + ", average turnaround " + Formats.decimal2(s.averageTurnaround())
                + ", average response " + Formats.decimal2(s.averageResponse())
                + ", CPU utilization " + Formats.percent2(s.cpuUtilizationPercent())
                + ", throughput " + Formats.decimal3(s.throughput()) + " processes/unit, makespan "
                + s.makespan() + " (observation window 0.." + s.makespan() + ").");
        return out.toString();
    }

    public String comparisonCsv(ComparisonResult comparison, OffsetDateTime at) {
        StringBuilder out = new StringBuilder();
        line(out, "# cpu-scheduling-simulator comparison");
        line(out, "# format_version=1");
        line(out, "# scenario_name=" + comparison.scenario().name());
        line(out, "# quantum=" + comparison.scenario().quantum());
        line(out, "# observation_window=0.." + comparison.results().get(AlgorithmType.FCFS).makespan());
        line(out, "# generated_at=" + Formats.timestamp(at));
        line(out, "algorithm,average_waiting_time,average_turnaround_time,average_response_time,"
                + "cpu_utilization_percent,throughput_processes_per_time_unit,makespan,dispatch_count,"
                + "total_waiting_time,total_turnaround_time,total_response_time");
        for (AlgorithmType type : AlgorithmType.values()) {
            SummaryMetrics s = comparison.results().get(type).summary();
            row(out, type.code(), Formats.decimal4(s.averageWaiting()), Formats.decimal4(s.averageTurnaround()),
                    Formats.decimal4(s.averageResponse()), Formats.decimal4(s.cpuUtilizationPercent()),
                    Formats.decimal4(s.throughput()), s.makespan(), s.dispatchCount(), s.totalWaiting(),
                    s.totalTurnaround(), s.totalResponse());
        }
        line(out, "");
        line(out, "process_id,arrival_time,burst_time,waiting_fcfs,waiting_sjf,waiting_rr,turnaround_fcfs,"
                + "turnaround_sjf,turnaround_rr,response_fcfs,response_sjf,response_rr");
        for (int index = 0; index < comparison.scenario().processes().size(); index++) {
            ProcessSpec p = comparison.scenario().processes().get(index);
            ProcessMetrics f = comparison.results().get(AlgorithmType.FCFS).processMetrics().get(index);
            ProcessMetrics s = comparison.results().get(AlgorithmType.SJF).processMetrics().get(index);
            ProcessMetrics r = comparison.results().get(AlgorithmType.RR).processMetrics().get(index);
            row(out, p.id(), p.arrivalTime(), p.burstTime(), f.waitingTime(), s.waitingTime(), r.waitingTime(),
                    f.turnaroundTime(), s.turnaroundTime(), r.turnaroundTime(),
                    f.responseTime(), s.responseTime(), r.responseTime());
        }
        return out.toString();
    }

    public void writeTo(Path target, String content) throws StorageException {
        AtomicFileWriter.writeString(target, content);
    }

    public static String safeName(String name) {
        return name.replaceAll("[^A-Za-z0-9 _-]", "_");
    }

    private static void line(StringBuilder out, String text) {
        out.append(text).append(NL);
    }

    private static void row(StringBuilder out, Object... values) {
        List<String> fields = new ArrayList<>();
        for (Object value : values) {
            fields.add(String.valueOf(value));
        }
        line(out, CsvCodec.formatRow(fields));
    }
}
