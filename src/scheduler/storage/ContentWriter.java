package scheduler.storage;

import java.io.IOException;
import java.io.Writer;

/** Streams content into an atomic temporary file. */
@FunctionalInterface
public interface ContentWriter {
    void writeTo(Writer writer) throws IOException;
}
