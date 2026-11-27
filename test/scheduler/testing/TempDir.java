package scheduler.testing;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.stream.Stream;

/** An isolated temporary directory, removed after each file-system test. */
public final class TempDir implements AutoCloseable {
    private final Path root;
    public TempDir() throws IOException { root = Files.createTempDirectory("cpusim-test-"); }
    public Path path() { return root; }
    public Path resolve(String relative) { return root.resolve(relative); }
    @Override public void close() throws IOException {
        try (Stream<Path> paths = Files.walk(root)) {
            for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) { Files.deleteIfExists(path); }
        }
    }
}
