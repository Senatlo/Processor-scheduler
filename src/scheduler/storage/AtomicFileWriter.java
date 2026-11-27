package scheduler.storage;

import java.io.IOException;
import java.io.Writer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.AccessDeniedException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.Locale;
import java.util.Objects;

/** Publishes once using ATOMIC_MOVE; never writes, deletes or truncates an existing target directly. */
public final class AtomicFileWriter {
    interface FileOperations {
        void move(Path temporary, Path target) throws IOException;
        void delete(Path temporary) throws IOException;
    }
    private static final FileOperations FILES = new FileOperations() {
        @Override public void move(Path temporary, Path target) throws IOException {
            Files.move(temporary, target, StandardCopyOption.ATOMIC_MOVE);
        }
        @Override public void delete(Path temporary) throws IOException { Files.deleteIfExists(temporary); }
    };

    private AtomicFileWriter() { }

    public static void writeString(Path target, String content) throws StorageException {
        Objects.requireNonNull(content, "content");
        write(target, writer -> writer.write(content));
    }

    public static void write(Path target, ContentWriter content) throws StorageException {
        write(target, content, FILES);
    }

    static void write(Path target, ContentWriter content, FileOperations operations) throws StorageException {
        Objects.requireNonNull(target, "target");
        Objects.requireNonNull(content, "content");
        Path destination = target.toAbsolutePath().normalize();
        Path temporary = null;
        boolean moveAttempted = false;
        try {
            if (Files.isDirectory(destination)) { throw new IOException("The destination is a directory"); }
            Path parent = destination.getParent();
            if (parent == null || !Files.isDirectory(parent)) {
                throw new IOException("The destination directory does not exist");
            }
            temporary = Files.createTempFile(parent, "." + destination.getFileName() + ".", ".tmp");
            try (Writer writer = Files.newBufferedWriter(temporary, StandardCharsets.UTF_8)) {
                content.writeTo(writer);
            }
            try (FileChannel channel = FileChannel.open(temporary, StandardOpenOption.WRITE)) { channel.force(true); }
            moveAttempted = true;
            operations.move(temporary, destination);
        } catch (IOException | RuntimeException failure) {
            boolean rejected = failure instanceof AtomicMoveNotSupportedException
                    || failure instanceof FileAlreadyExistsException;
            boolean known = !moveAttempted || rejected;
            String message = "Could not save \"" + target + "\": " + reason(failure)
                    + ". Your current work remains in memory. Check the destination before retrying.";
            if (known) { message += " The application did not replace the target."; }
            StorageException wrapped = new StorageException(message, failure, known);
            if (temporary != null) {
                try { operations.delete(temporary); }
                catch (IOException | RuntimeException cleanup) {
                    wrapped.addSuppressed(cleanup);
                    failure.addSuppressed(cleanup);
                    wrapped = withLeftover(wrapped, temporary);
                }
            }
            throw wrapped;
        }
    }

    private static StorageException withLeftover(StorageException original, Path temporary) {
        StorageException result = new StorageException(original.userMessage()
                + " Temporary file could not be removed: " + temporary + ".", original.getCause(),
                original.targetKnownUnchanged());
        for (Throwable suppressed : original.getSuppressed()) { result.addSuppressed(suppressed); }
        return result;
    }

    private static String reason(Throwable failure) {
        if (failure instanceof AtomicMoveNotSupportedException || failure instanceof FileAlreadyExistsException) {
            return "This location does not support the required atomic save. Choose another location. "
                    + "No non-atomic replacement was attempted";
        }
        if (failure instanceof AccessDeniedException) {
            return "The file may be open in another program (for example Excel) or read-only. Close it and try again";
        }
        String message = failure.getMessage();
        if (message != null && message.toLowerCase(Locale.ROOT).contains("space")) { return "The disk is full"; }
        return message == null || message.isBlank() ? failure.getClass().getSimpleName() : message;
    }
}
