package scheduler.ui;

import java.util.function.IntSupplier;
import javax.swing.Timer;
import scheduler.controller.PlaybackController;
import scheduler.controller.PlaybackState;

/** Owns exactly one Swing timer; playback state is the authority for whether it runs. */
public final class PlaybackTimer {
    private final Timer timer;
    public PlaybackTimer(PlaybackController playback, IntSupplier transferHoldMillis) {
        timer = new Timer(playback.speed().delayMs(), e -> playback.tick());
        timer.setRepeats(false);
        playback.addChangeListener(() -> {
            if (playback.state() == PlaybackState.PLAYING) {
                timer.setInitialDelay(Math.max(playback.speed().delayMs(), transferHoldMillis.getAsInt()));
                timer.restart();
            } else { timer.stop(); }
        });
    }
    public void stop() { timer.stop(); }
}
