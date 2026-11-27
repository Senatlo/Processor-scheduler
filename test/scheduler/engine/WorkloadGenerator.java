package scheduler.engine;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import scheduler.model.AlgorithmType;
import scheduler.model.ProcessSpec;
import scheduler.model.Scenario;

/**
 * The reproducible workload generator of TC-ENG-17/18 and TC-MET-02 (QA-02 §5.1): seed 20261016, n 1–12,
 * arrival 0–30, burst 1–10, q 1–6, drawn in the documented order.
 */
final class WorkloadGenerator {

    static final long SEED = 20261016L;

    private WorkloadGenerator() {
    }

    /** Scenarios G-0 … G-(count−1). The same count always gives the same list. */
    static List<Scenario> generate(int count) {
        Random random = new Random(SEED);
        List<Scenario> scenarios = new ArrayList<>(count);
        for (int k = 0; k < count; k++) {
            int n = 1 + random.nextInt(12);
            int quantum = 1 + random.nextInt(6);
            List<ProcessSpec> processes = new ArrayList<>(n);
            for (int i = 1; i <= n; i++) {
                int arrival = random.nextInt(31);
                int burst = 1 + random.nextInt(10);
                processes.add(new ProcessSpec("P" + i, arrival, burst));
            }
            scenarios.add(new Scenario("G-" + k, processes, quantum));
        }
        return scenarios;
    }

    /** Everything needed to reproduce a failure: seed, scenario, algorithm and the DES-05 section 3.1 CSV text. */
    static String describe(Scenario scenario, AlgorithmType algorithm) {
        StringBuilder text = new StringBuilder();
        text.append("seed=").append(SEED).append(" scenario=").append(scenario.name())
                .append(" algorithm=").append(algorithm.code()).append('\n')
                .append("# format_version=1\n# name=").append(scenario.name())
                .append("\n# quantum=").append(scenario.quantum())
                .append("\nprocess_id,arrival_time,burst_time\n");
        for (ProcessSpec p : scenario.processes()) {
            text.append(p.id()).append(',').append(p.arrivalTime()).append(',').append(p.burstTime()).append('\n');
        }
        return text.toString();
    }
}
