package scheduler.storage;

import java.util.List;
import java.util.Objects;

import scheduler.model.AlgorithmType;
import scheduler.model.Formats;
import scheduler.model.SimulationResult;
import scheduler.model.SummaryMetrics;

/** Stored metric text is retained verbatim for the history tampering check (DES-05 section 5). */
public record HistoryRow(AlgorithmType algorithm, String averageWaiting, String averageTurnaround,
                         String averageResponse, String cpuUtilizationPercent, String throughput, int makespan) {
    public HistoryRow {
        Objects.requireNonNull(algorithm, "algorithm");
        for (String value : List.of(averageWaiting, averageTurnaround, averageResponse,
                cpuUtilizationPercent, throughput)) {
            double number = Double.parseDouble(value);
            if (!Double.isFinite(number) || number < 0) {
                throw new IllegalArgumentException("History metrics must be finite and nonnegative");
            }
        }
        if (Double.parseDouble(cpuUtilizationPercent) > 100 || makespan < 1) {
            throw new IllegalArgumentException("Invalid history utilization or makespan");
        }
    }

    /** A row in the canonical four-decimal file format. */
    public static HistoryRow from(SimulationResult result) {
        SummaryMetrics s = result.summary();
        return new HistoryRow(result.algorithm(), Formats.decimal4(s.averageWaiting()),
                Formats.decimal4(s.averageTurnaround()), Formats.decimal4(s.averageResponse()),
                Formats.decimal4(s.cpuUtilizationPercent()), Formats.decimal4(s.throughput()), s.makespan());
    }

    public boolean matches(SimulationResult recalculated) {
        return equals(from(recalculated));
    }
}
