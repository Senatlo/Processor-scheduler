package scheduler.model;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/**
 * The built-in example workloads EX-1…EX-7. Their contents are owned by DES-04 §9; each scenario is named after
 * its example, so loading an example also sets the scenario name.
 */
public final class ExampleWorkloads {

    /** One built-in example: its ID, display name, teaching purpose and scenario. */
    public record Example(String id, String name, String description, Scenario scenario) {

        public Example {
            Objects.requireNonNull(id, "id");
            Objects.requireNonNull(description, "description");
            Objects.requireNonNull(scenario, "scenario");
            if (!scenario.name().equals(name)) {
                throw new IllegalArgumentException("The scenario must be named after its example");
            }
        }
    }

    private static final List<Example> ALL = List.of(
            example("EX-1", "Textbook example",
                    "The classic FCFS vs SJF comparison. The RR boundary rule is visible at t=2.", 2,
                    p("P1", 0, 6), p("P2", 1, 3), p("P3", 2, 1)),
            example("EX-2", "Convoy effect",
                    "A long job delays short ones under FCFS. SJF and RR help.", 2,
                    p("L", 0, 8), p("A", 0, 1), p("B", 0, 1), p("C", 0, 1)),
            example("EX-3", "CPU idle gaps",
                    "Idle time at the start and in the middle, and its effect on utilisation.", 2,
                    p("P1", 2, 3), p("P2", 4, 2), p("P3", 12, 4)),
            example("EX-4", "Tie-breaking",
                    "Simultaneous arrivals, and SJF ties broken by input order.", 2,
                    p("A", 0, 4), p("B", 0, 4), p("C", 0, 2)),
            example("EX-5", "Round Robin classroom",
                    "A fuller RR demonstration, with arrivals during slices and at boundaries.", 3,
                    p("P1", 0, 5), p("P2", 1, 3), p("P3", 2, 8), p("P4", 3, 6), p("P5", 4, 2)),
            largeWorkload(),
            example("EX-7", "Increment a memory value", "LOAD 10, ADD 1, and STORE 11 into memory.", 2,
                    p("P1", 0, 3)));

    private ExampleWorkloads() {
    }

    /** All examples in ID order; the list is unmodifiable. */
    public static List<Example> all() {
        return ALL;
    }

    private static Example example(String id, String name, String description, int quantum,
                                   ProcessSpec... processes) {
        return new Example(id, name, description, new Scenario(name, List.of(processes), quantum));
    }

    private static ProcessSpec p(String id, int arrival, int burst) {
        return new ProcessSpec(id, arrival, burst);
    }

    /**
     * EX-6: P001…P100 with arrival ((i−1)·7) mod 300 and burst 1 + ((i−1)·13) mod 30, quantum 4 (DES-04 §9).
     */
    private static Example largeWorkload() {
        String name = "Large workload";
        List<ProcessSpec> processes = new ArrayList<>(Limits.MAX_PROCESSES);
        for (int i = 1; i <= Limits.MAX_PROCESSES; i++) {
            String id = String.format(Locale.ROOT, "P%03d", i);
            processes.add(new ProcessSpec(id, ((i - 1) * 7) % 300, 1 + ((i - 1) * 13) % 30));
        }
        return new Example("EX-6", name, "Scrolling, zoom and responsiveness at the 100-process limit.",
                new Scenario(name, processes, 4));
    }
}
