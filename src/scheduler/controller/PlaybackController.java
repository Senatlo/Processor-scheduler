package scheduler.controller;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import scheduler.engine.SnapshotCalculator;
import scheduler.model.SimulationResult;
import scheduler.model.TimelineSnapshot;

/** EDT-confined playback state machine with no UI dependency (DES-02 §5). */
public final class PlaybackController {
    private final List<Runnable> listeners = new ArrayList<>();
    private PlaybackState state = PlaybackState.IDLE;
    private PlaybackSpeed speed = PlaybackSpeed.HALF;
    private SimulationResult result;
    private int time;

    public PlaybackState state() { return state; }
    public PlaybackSpeed speed() { return speed; }
    public int time() { return time; }
    public Optional<SimulationResult> result() { return Optional.ofNullable(result); }

    public void load(SimulationResult loaded) {
        Objects.requireNonNull(loaded, "result");
        boolean changed = result != loaded || time != 0 || state != PlaybackState.READY;
        result = loaded;
        time = 0;
        state = PlaybackState.READY;
        if (changed) { notifyListeners(); }
    }

    public void clear() {
        if (state == PlaybackState.IDLE) { return; }
        result = null;
        time = 0;
        state = PlaybackState.IDLE;
        notifyListeners();
    }

    public boolean canPlay() { return state == PlaybackState.READY || state == PlaybackState.PAUSED; }
    public boolean canPause() { return state == PlaybackState.PLAYING; }
    public boolean canStep() { return canPlay(); }
    public boolean canReset() { return state != PlaybackState.IDLE && state != PlaybackState.READY; }
    public boolean canSkipToEnd() { return state != PlaybackState.IDLE && state != PlaybackState.FINISHED; }

    public boolean play() { return change(canPlay(), PlaybackState.PLAYING, time); }
    public boolean pause() { return change(canPause(), PlaybackState.PAUSED, time); }
    public boolean reset() { return change(canReset(), PlaybackState.READY, 0); }
    public boolean skipToEnd() {
        return canSkipToEnd() && change(true, PlaybackState.FINISHED, result.makespan());
    }
    public boolean step() { return advance(canStep(), PlaybackState.PAUSED); }
    public boolean stepBack() {
        return time > 0 && (state == PlaybackState.PAUSED || state == PlaybackState.FINISHED)
                && change(true, PlaybackState.PAUSED, time - 1);
    }
    public boolean advanceTo(int target) {
        if (!canStep() || target <= time || target > result.makespan()) { return false; }
        return change(true, target == result.makespan() ? PlaybackState.FINISHED : PlaybackState.PAUSED, target);
    }
    public boolean tick() { return advance(state == PlaybackState.PLAYING, PlaybackState.PLAYING); }

    private boolean advance(boolean allowed, PlaybackState nextState) {
        if (!allowed) { return false; }
        int next = time + 1;
        return change(true, next == result.makespan() ? PlaybackState.FINISHED : nextState, next);
    }

    private boolean change(boolean allowed, PlaybackState nextState, int nextTime) {
        if (!allowed) { return false; }
        state = nextState;
        time = nextTime;
        notifyListeners();
        return true;
    }

    public void setSpeed(PlaybackSpeed selected) {
        Objects.requireNonNull(selected, "speed");
        if (speed != selected) { speed = selected; notifyListeners(); }
    }

    public TimelineSnapshot snapshot() {
        if (result == null) { throw new IllegalStateException("No simulation is loaded"); }
        return SnapshotCalculator.at(result, time);
    }

    public void addChangeListener(Runnable listener) { listeners.add(Objects.requireNonNull(listener, "listener")); }
    private void notifyListeners() { for (Runnable listener : List.copyOf(listeners)) { listener.run(); } }
}
