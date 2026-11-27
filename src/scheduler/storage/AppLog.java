package scheduler.storage;

import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/** Best-effort synchronized log publication; failures never escape into application features. */
public final class AppLog {
    private final Path directory;
    private final TextFileWriter writer;
    private final Clock clock;
    private boolean failureReported;
    public AppLog(Path directory) { this(directory, AtomicFileWriter::writeString, Clock.systemDefaultZone()); }
    AppLog(Path directory, TextFileWriter writer, Clock clock) {
        this.directory = directory; this.writer = writer; this.clock = clock;
    }
    public void info(String component, String message) { append("INFO", component, message, null); }
    public void warn(String component, String message) { append("WARN", component, message, null); }
    public void error(String component, String message) { append("ERROR", component, message, null); }
    public void error(String component, String message, Throwable cause) { append("ERROR", component, message, cause); }
    private synchronized void append(String level, String component, String message, Throwable cause) {
        try {
            Files.createDirectories(directory);
            Path active = directory.resolve("app.log");
            String previous = Files.exists(active) ? Files.readString(active, StandardCharsets.UTF_8) : "";
            String timestamp = DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH:mm:ss.SSSxxx", Locale.ROOT)
                    .format(OffsetDateTime.now(clock));
            String line = String.format(Locale.ROOT, "%s %-5s %s %s\r\n", timestamp, level,
                    singleLine(component), singleLine(message));
            if (cause != null) {
                StringWriter stack = new StringWriter();
                cause.printStackTrace(new PrintWriter(stack));
                for (String part : stack.toString().split("\\R")) { line += "    " + part + "\r\n"; }
            }
            if (Files.exists(active) && Files.size(active) >= 1_048_576L) {
                writer.write(directory.resolve("app.log.1"), previous);
                previous = "";
            }
            writer.write(active, previous + line);
        } catch (IOException | StorageException | RuntimeException e) {
            if (!failureReported) {
                failureReported = true;
                System.err.println("Application logging unavailable: " + e.getMessage());
            }
        }
    }
    private static String singleLine(String value) { return value.replace('\r', ' ').replace('\n', ' '); }
}
