package scheduler.controller;

import java.util.ArrayList;
import java.util.List;
import scheduler.engine.Fixtures;
import scheduler.engine.SchedulerEngine;
import scheduler.model.AlgorithmType;
import scheduler.model.SimulationResult;
import scheduler.model.TimelineSnapshot;
import scheduler.testing.Check;
import scheduler.testing.TestSuite;

/** Literal state/time expectations from QA-02 §5.3 and exhaustive invalid-command checks. */
public final class PlaybackControllerTest implements TestSuite {
    @Override public String name() { return "PlaybackControllerTest"; }
    @Override public List<Test> tests() {
        return List.of(
                new Test("TC-PLAY-01 initial and loaded state", PlaybackControllerTest::initial),
                new Test("TC-PLAY-02 steps finish exactly at ten", PlaybackControllerTest::steps),
                new Test("TC-PLAY-03 ticks finish exactly at ten", PlaybackControllerTest::ticks),
                new Test("TC-PLAY-04 paused ticks are ignored and resume at five", PlaybackControllerTest::pause),
                new Test("TC-PLAY-05 reset from paused playing and finished", PlaybackControllerTest::reset),
                new Test("TC-PLAY-06 speeds preserve time and snapshot sequence", PlaybackControllerTest::speeds),
                new Test("TC-PLAY-07 skip from every valid state", PlaybackControllerTest::skip),
                new Test("TC-PLAY-08 every invalid transition is ignored", PlaybackControllerTest::invalid),
                new Test("TC-PLAY-10 playback retains the immutable result", PlaybackControllerTest::immutable),
                new Test("UNIT guided jump advances once and rejects invalid targets", PlaybackControllerTest::guidedJump),
                new Test("UNIT guided Previous restores the prior immutable snapshot", PlaybackControllerTest::guidedBack),
                new Test("UNIT playback notifies only on an effective change", PlaybackControllerTest::listeners));
    }

    private static SimulationResult result() { return new SchedulerEngine().simulate(Fixtures.f01(2), AlgorithmType.RR); }
    private static PlaybackController loaded() {
        PlaybackController playback = new PlaybackController();
        playback.load(result());
        return playback;
    }
    private static void expect(PlaybackController playback, PlaybackState state, int time) {
        Check.equal(state, playback.state(), "state");
        Check.equal(time, playback.time(), "time");
    }
    private static void initial() {
        PlaybackController playback = new PlaybackController();
        expect(playback, PlaybackState.IDLE, 0);
        Check.isFalse(playback.canPlay(), "idle cannot play");
        Check.isTrue(playback.result().isEmpty(), "idle result");
        Check.throwsType(IllegalStateException.class, playback::snapshot, "idle snapshot");
        playback.load(result());
        expect(playback, PlaybackState.READY, 0);
        Check.equal(PlaybackSpeed.HALF, playback.speed(), "default speed");
        Check.equal("P1", playback.snapshot().runningProcessId(), "CPU at zero");
    }
    private static void steps() {
        PlaybackController playback = loaded();
        for (int time = 1; time <= 10; time++) {
            Check.isTrue(playback.step(), "valid step");
            expect(playback, time == 10 ? PlaybackState.FINISHED : PlaybackState.PAUSED, time);
        }
        Check.isFalse(playback.step(), "finished step ignored");
    }
    private static void guidedJump() {
        PlaybackController playback = loaded();
        List<Integer> times = new ArrayList<>();
        playback.addChangeListener(() -> times.add(playback.time()));
        Check.isTrue(playback.advanceTo(5), "jump from READY");
        expect(playback, PlaybackState.PAUSED, 5);
        Check.equal("P1", playback.snapshot().runningProcessId(), "literal CPU at five");
        Check.equal(List.of(5), times, "jump notifies once");
        Check.isFalse(playback.advanceTo(4), "no backwards jump");
        Check.isFalse(playback.advanceTo(11), "no jump beyond makespan");
        playback.play();
        Check.isFalse(playback.advanceTo(10), "no jump during Play");
        expect(playback, PlaybackState.PLAYING, 5);
        playback.pause();
        Check.isTrue(playback.advanceTo(10), "jump to makespan");
        expect(playback, PlaybackState.FINISHED, 10);
    }
    private static void ticks() {
        PlaybackController playback = loaded();
        Check.isTrue(playback.play(), "play");
        for (int time = 1; time <= 10; time++) {
            Check.isTrue(playback.tick(), "tick");
            expect(playback, time == 10 ? PlaybackState.FINISHED : PlaybackState.PLAYING, time);
        }
        Check.isFalse(playback.tick(), "finished tick ignored");
    }
    private static void guidedBack() {
        PlaybackController playback = loaded();
        Check.isFalse(playback.stepBack(), "can't rewind READY at zero");
        playback.play();
        playback.tick();
        Check.isFalse(playback.stepBack(), "rewind requires paused or finished playback");
        var loadedResult = playback.result().orElseThrow();
        playback.skipToEnd();
        Check.isTrue(playback.stepBack(), "rewind from finish");
        expect(playback, PlaybackState.PAUSED, 9);
        Check.equal("P1", playback.snapshot().runningProcessId(), "CPU at nine");
        Check.same(loadedResult, playback.result().orElseThrow(), "immutable result reused");
    }
    private static void pause() {
        PlaybackController playback = loaded();
        playback.play();
        for (int i = 0; i < 4; i++) { playback.tick(); }
        Check.isTrue(playback.pause(), "pause");
        Check.isFalse(playback.tick(), "paused tick");
        expect(playback, PlaybackState.PAUSED, 4);
        playback.play();
        playback.tick();
        expect(playback, PlaybackState.PLAYING, 5);
    }
    private static void reset() {
        PlaybackController playback = loaded();
        Check.isFalse(playback.reset(), "ready reset is unchanged");
        for (int i = 0; i < 5; i++) { playback.step(); }
        Check.isTrue(playback.reset(), "paused reset");
        expect(playback, PlaybackState.READY, 0);
        playback.play();
        for (int i = 0; i < 3; i++) { playback.tick(); }
        Check.isTrue(playback.reset(), "playing reset");
        expect(playback, PlaybackState.READY, 0);
        playback.skipToEnd();
        Check.isTrue(playback.reset(), "finished reset");
        expect(playback, PlaybackState.READY, 0);
    }
    private static void speeds() {
        int[] delays = {2000, 1000, 500, 250, 100};
        List<TimelineSnapshot> first = null;
        int index = 0;
        for (PlaybackSpeed speed : PlaybackSpeed.values()) {
            PlaybackController playback = loaded();
            playback.setSpeed(speed);
            Check.equal(delays[index++], speed.delayMs(), "delay");
            expect(playback, PlaybackState.READY, 0);
            List<TimelineSnapshot> snapshots = new ArrayList<>();
            snapshots.add(playback.snapshot());
            playback.play();
            for (int time = 1; time <= 10; time++) {
                playback.tick();
                snapshots.add(playback.snapshot());
                if (time == 4) {
                    playback.setSpeed(PlaybackSpeed.TEN);
                    expect(playback, PlaybackState.PLAYING, 4);
                }
            }
            if (first == null) { first = List.copyOf(snapshots); }
            else { Check.equal(first, snapshots, "speed-independent snapshots"); }
        }
    }
    private static void skip() {
        for (PlaybackState state : List.of(PlaybackState.READY, PlaybackState.PLAYING, PlaybackState.PAUSED)) {
            PlaybackController playback = loaded();
            if (state == PlaybackState.PLAYING) { playback.play(); }
            if (state == PlaybackState.PAUSED) { playback.step(); }
            Check.isTrue(playback.skipToEnd(), "skip " + state);
            expect(playback, PlaybackState.FINISHED, 10);
            Check.isFalse(playback.skipToEnd(), "finished skip");
        }
    }
    private static void invalid() {
        // Literal validity table, in command order play,pause,step,tick,reset,skip (DES-02 §5).
        boolean[][] allowed = {{false,false,false,false,false,false}, {true,false,true,false,false,true},
                {false,true,false,true,true,true}, {true,false,true,false,true,true},
                {false,false,false,false,true,false}};
        for (PlaybackState state : PlaybackState.values()) {
            for (int command = 0; command < 6; command++) {
                if (allowed[state.ordinal()][command]) { continue; }
                PlaybackController playback = new PlaybackController();
                if (state != PlaybackState.IDLE) { playback.load(result()); }
                if (state == PlaybackState.PLAYING) { playback.play(); }
                if (state == PlaybackState.PAUSED) { playback.step(); }
                if (state == PlaybackState.FINISHED) { playback.skipToEnd(); }
                int before = playback.time();
                boolean changed = switch (command) {
                    case 0 -> playback.play(); case 1 -> playback.pause(); case 2 -> playback.step();
                    case 3 -> playback.tick(); case 4 -> playback.reset(); case 5 -> playback.skipToEnd();
                    default -> throw new AssertionError();
                };
                Check.isFalse(changed, "invalid command " + command + " in " + state);
                expect(playback, state, before);
            }
        }
    }
    private static void immutable() {
        SimulationResult original = result();
        PlaybackController playback = new PlaybackController();
        playback.load(original);
        playback.step(); playback.play(); playback.tick(); playback.reset(); playback.skipToEnd();
        Check.same(original, playback.result().orElseThrow(), "result identity");
        Check.equal(result(), original, "unchanged result");
        playback.clear();
        expect(playback, PlaybackState.IDLE, 0);
    }
    private static void listeners() {
        PlaybackController playback = new PlaybackController();
        int[] count = {0};
        playback.addChangeListener(() -> count[0]++);
        playback.clear(); playback.play(); playback.setSpeed(PlaybackSpeed.HALF);
        Check.equal(0, count[0], "unchanged commands");
        SimulationResult result = result();
        playback.load(result); playback.load(result); playback.reset();
        Check.equal(1, count[0], "one effective load");
        playback.play(); playback.play(); playback.setSpeed(PlaybackSpeed.TEN);
        Check.equal(3, count[0], "play and speed notifications");
        playback.load(result);
        Check.equal(PlaybackSpeed.TEN, playback.speed(), "load retains speed");
        playback.clear(); playback.clear();
        Check.equal(5, count[0], "load and clear notifications");
    }
}
