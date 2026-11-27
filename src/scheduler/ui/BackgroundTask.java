package scheduler.ui;

import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.function.Consumer;
import javax.swing.SwingWorker;
import scheduler.engine.InvalidScenarioException;
import scheduler.storage.ScenarioFormatException;
import scheduler.storage.StorageException;

/** Runs compute work off the EDT and applies its result on the EDT (DES-02 section 7). */
public final class BackgroundTask {
    private BackgroundTask() { }
    public static <T> void run(Callable<T> compute, Consumer<T> apply, Consumer<Throwable> fail) {
        new SwingWorker<T, Void>() {
            @Override protected T doInBackground() throws Exception { return compute.call(); }
            @Override protected void done() {
                try { apply.accept(get()); }
                catch (InterruptedException e) { Thread.currentThread().interrupt(); fail.accept(e); }
                catch (ExecutionException e) {
                    Throwable cause = e.getCause();
                    if (cause instanceof StorageException || cause instanceof ScenarioFormatException
                            || cause instanceof InvalidScenarioException) { fail.accept(cause); }
                    else { fail.accept(cause); unexpected(cause); }
                }
            }
        }.execute();
    }
    private static void unexpected(Throwable t) {
        Thread.UncaughtExceptionHandler handler = Thread.getDefaultUncaughtExceptionHandler();
        if (handler != null) { handler.uncaughtException(Thread.currentThread(), t); }
    }
}
