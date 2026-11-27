package scheduler.engine;

import scheduler.model.AlgorithmType;
import scheduler.model.Scenario;

/**
 * A scheduling algorithm (DES-02 §3.2). Implementations follow DES-03 §4 exactly, are stateless and are safe to
 * call from any thread.
 */
public interface SchedulingAlgorithm {

    /** The algorithm this implementation schedules. */
    AlgorithmType type();

    /**
     * Schedules a scenario. <b>Pre:</b> the scenario is not empty and its slice count has already been checked
     * (DES-03 §8.4). <b>Post:</b> the trace satisfies DES-03 §6 and §7 and invariants I1–I4 and I7–I10.
     */
    ScheduleTrace schedule(Scenario scenario);
}
