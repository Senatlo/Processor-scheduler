package scheduler.storage;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Objects;

/** Lazily created local directories (DES-05 section 2). */
public final class DataDirectory {
    private final Path root;
    public DataDirectory(Path root) { this.root = Objects.requireNonNull(root, "root").toAbsolutePath().normalize(); }
    public static DataDirectory resolve() {
        String configured = System.getProperty("cpusim.dataDir");
        return new DataDirectory(Path.of(configured == null || configured.isBlank() ? "data" : configured));
    }
    public Path root() { return root; }
    public Path scenarios() { return root.resolve("scenarios"); }
    public Path exports() { return root.resolve("exports"); }
    public Path history() { return root.resolve("history"); }
    public Path logs() { return root.resolve("logs"); }
    public Path ensure(Path directory) throws StorageException {
        try { return Files.createDirectories(directory); }
        catch (IOException | SecurityException e) {
            throw new StorageException("Could not create directory \"" + directory + "\": " + e.getMessage(), e, true);
        }
    }
}
