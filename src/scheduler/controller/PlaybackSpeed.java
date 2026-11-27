package scheduler.controller;

/** Whole-time-unit playback delays from DES-02 §4.2. */
public enum PlaybackSpeed {
    HALF("0.5x (Slow)", 2000), NORMAL("1x (Normal)", 1000),
    DOUBLE("2x", 500), QUADRUPLE("4x", 250), TEN("10x", 100);

    private final String label;
    private final int delay;

    PlaybackSpeed(String label, int delay) {
        this.label = label;
        this.delay = delay;
    }

    public String label() { return label; }
    public int delayMs() { return delay; }
    @Override public String toString() { return label; }
}
