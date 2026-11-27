package scheduler.storage;

import java.nio.file.Path;

/** Injectable publication seam used by history and logging tests. */
@FunctionalInterface
public interface TextFileWriter {
    void write(Path target, String content) throws StorageException;
}
