package scheduler.model;

import java.util.List;
import java.util.Objects;

/**
 * The ready queue after all events at one instant, front first (DES-02 §2.2; DES-03 §7). For SJF the list is
 * ordered by the next pick.
 */
public record ReadyQueueSnapshot(int time, List<String> processIds) {

    public ReadyQueueSnapshot {
        if (time < 0) {
            throw new IllegalArgumentException("time must be >= 0");
        }
        processIds = List.copyOf(Objects.requireNonNull(processIds, "processIds"));
        for (String id : processIds) {
            if (!Limits.isValidId(id)) {
                throw new IllegalArgumentException("Invalid process ID in queue: " + id);
            }
        }
    }
}
