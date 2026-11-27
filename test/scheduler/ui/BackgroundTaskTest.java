package scheduler.ui;

import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import javax.swing.SwingUtilities;
import scheduler.storage.StorageException;
import scheduler.testing.Check;
import scheduler.testing.TestSuite;

/** Verifies actual SwingWorker threads and error propagation rather than simulating its callbacks. */
public final class BackgroundTaskTest implements TestSuite {
    @Override public String name() { return "BackgroundTaskTest"; }
    @Override public List<Test> tests() {
        return List.of(new Test("UNIT UI worker computes off EDT and applies on EDT", BackgroundTaskTest::threads),
                new Test("UNIT UI worker expected failure uses only failure callback", BackgroundTaskTest::expected),
                new Test("UNIT UI worker unexpected failure reaches default handler once", BackgroundTaskTest::unexpected));
    }
    private static void await(CountDownLatch latch) throws Exception {
        Check.isTrue(latch.await(10, TimeUnit.SECONDS), "worker completed before timeout");
        SwingUtilities.invokeAndWait(() -> { });
    }
    private static void threads() throws Exception {
        CountDownLatch done = new CountDownLatch(1);
        AtomicReference<String> problem = new AtomicReference<>();
        SwingUtilities.invokeAndWait(() -> BackgroundTask.run(() -> {
            if (SwingUtilities.isEventDispatchThread()) { problem.set("compute ran on EDT"); }
            return "computed";
        }, value -> {
            if (!SwingUtilities.isEventDispatchThread() || !value.equals("computed")) { problem.set("apply invalid"); }
            done.countDown();
        }, failure -> { problem.set(failure.toString()); done.countDown(); }));
        await(done);
        Check.equal(null, problem.get(), "compute/apply threading");
    }
    private static void expected() throws Exception {
        CountDownLatch done = new CountDownLatch(1);
        AtomicReference<Throwable> observed = new AtomicReference<>();
        AtomicInteger handlers = new AtomicInteger();
        AtomicInteger apply = new AtomicInteger();
        Thread.UncaughtExceptionHandler original = Thread.getDefaultUncaughtExceptionHandler();
        StorageException expected = new StorageException("expected storage failure", null, true);
        try {
            Thread.setDefaultUncaughtExceptionHandler((thread, failure) -> handlers.incrementAndGet());
            SwingUtilities.invokeAndWait(() -> BackgroundTask.run(() -> { throw expected; }, value -> {
                apply.incrementAndGet(); done.countDown();
            }, failure -> {
                observed.set(SwingUtilities.isEventDispatchThread() ? failure : new AssertionError("fail off EDT"));
                done.countDown();
            }));
            await(done);
            Check.same(expected, observed.get(), "unwrapped expected exception");
            Check.equal(0, apply.get(), "no apply on failure");
            Check.equal(0, handlers.get(), "expected failure not unexpected");
        } finally { Thread.setDefaultUncaughtExceptionHandler(original); }
    }
    private static void unexpected() throws Exception {
        CountDownLatch done = new CountDownLatch(1);
        AtomicInteger handlers = new AtomicInteger();
        AtomicInteger cleanup = new AtomicInteger();
        AtomicReference<Throwable> observed = new AtomicReference<>();
        Thread.UncaughtExceptionHandler original = Thread.getDefaultUncaughtExceptionHandler();
        IllegalStateException expected = new IllegalStateException("unexpected test failure");
        try {
            Thread.setDefaultUncaughtExceptionHandler((thread, failure) -> {
                observed.set(failure); handlers.incrementAndGet(); done.countDown();
            });
            SwingUtilities.invokeAndWait(() -> BackgroundTask.run(() -> { throw expected; }, ignored -> { },
                    failure -> cleanup.incrementAndGet()));
            await(done);
            Check.same(expected, observed.get(), "unwrapped unexpected exception");
            Check.equal(1, handlers.get(), "single handler delivery");
            Check.equal(1, cleanup.get(), "single failure cleanup");
        } finally { Thread.setDefaultUncaughtExceptionHandler(original); }
    }
}
