package scheduler;

import java.time.Clock;
import javax.swing.SwingUtilities;
import javax.swing.UnsupportedLookAndFeelException;
import scheduler.controller.AppController;
import scheduler.controller.PlaybackController;
import scheduler.controller.ScenarioEditor;
import scheduler.engine.ComparisonService;
import scheduler.engine.SchedulerEngine;
import scheduler.engine.TraceInvariantException;
import scheduler.storage.AppLog;
import scheduler.storage.DataDirectory;
import scheduler.storage.HistoryStore;
import scheduler.storage.ResultExporter;
import scheduler.storage.ScenarioFileStore;
import scheduler.ui.BackgroundTask;
import scheduler.ui.Dialogs;
import scheduler.ui.SchedulerFrame;
import scheduler.ui.WorkspaceTheme;

/** Java SE 17 desktop entry point; all Swing initialization runs on the event dispatch thread. */
public final class Main {
    private Main() { }
    public static void main(String[] args) {
        DataDirectory data = DataDirectory.resolve(); AppLog log = new AppLog(data.logs());
        Thread.setDefaultUncaughtExceptionHandler((thread, failure) -> {
            BackgroundTask.run(() -> { log.error("application", "Unexpected failure", failure); return Boolean.TRUE; }, ignored -> {
                if (failure instanceof TraceInvariantException) {
                    Dialogs.message(null, "Unexpected Error", "The simulation produced an inconsistent schedule, which indicates a program defect. The result was not displayed.");
                } else {
                    Dialogs.message(null, "Unexpected Error", "Something went wrong: " + failure.getClass().getSimpleName()
                            + ": " + failure.getMessage() + ". The application will keep running. Details were written to data/logs/app.log.");
                }
            }, ignored -> System.err.println("Unable to report unexpected failure: " + failure));
        });
        SwingUtilities.invokeLater(() -> {
            try { WorkspaceTheme.install(); }
            catch (UnsupportedLookAndFeelException e) {
                BackgroundTask.run(() -> { log.warn("ui", "Workspace theme unavailable: " + e.getMessage()); return Boolean.TRUE; }, ignored -> { }, ignored -> System.err.println(e));
            }
            SchedulerEngine engine = new SchedulerEngine();
            AppController app = new AppController(new ScenarioEditor(), new PlaybackController(), engine,
                    new ComparisonService(engine), new ScenarioFileStore(), new ResultExporter(),
                    new HistoryStore(data.history(), log), log, Clock.systemDefaultZone());
            SchedulerFrame frame = new SchedulerFrame(app, data, log); frame.setVisible(true);
            BackgroundTask.run(() -> { log.info("application", "Start"); return Boolean.TRUE; }, ignored -> frame.refreshHistory(), ignored -> frame.refreshHistory());
        });
    }
}
