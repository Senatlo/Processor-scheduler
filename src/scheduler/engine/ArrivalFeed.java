package scheduler.engine;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Consumer;

import scheduler.model.ProcessSpec;
import scheduler.model.Scenario;

/**
 * The processes of one scenario in arrival order, handed out as the simulated clock passes their arrival times
 * (DES-03 §3). Used by one scheduling call only.
 */
final class ArrivalFeed {

    private final List<ProcessSpec> order;
    private int next;

    ArrivalFeed(Scenario scenario) {
        List<ProcessSpec> sorted = new ArrayList<>(scenario.processes());
        // List.sort is stable, so equal arrival times keep the input order: the (A, idx) arrival order of DES-03 §3.
        sorted.sort(Comparator.comparingInt(ProcessSpec::arrivalTime));
        this.order = sorted;
    }

    boolean hasMore() {
        return next < order.size();
    }

    /** The arrival time of the next process not yet admitted. <b>Pre:</b> {@link #hasMore()}. */
    int nextArrivalTime() {
        return order.get(next).arrivalTime();
    }

    /** Admits, in arrival order, every remaining process with {@code A <= time}. */
    void admitUpTo(int time, Consumer<ProcessSpec> admit) {
        while (next < order.size() && order.get(next).arrivalTime() <= time) {
            admit.accept(order.get(next++));
        }
    }

    /** Admits, in arrival order, every remaining process with {@code A < time} (arrivals inside a running slice). */
    void admitBefore(int time, Consumer<ProcessSpec> admit) {
        while (next < order.size() && order.get(next).arrivalTime() < time) {
            admit.accept(order.get(next++));
        }
    }
}
