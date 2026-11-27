package scheduler.controller;

/** Playback modes, separate from the process states (DES-02 §5). */
public enum PlaybackState {
    IDLE, READY, PLAYING, PAUSED, FINISHED
}
