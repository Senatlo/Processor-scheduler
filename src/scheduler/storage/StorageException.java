package scheduler.storage;

/** A local I/O failure with a bounded statement about publication (DES-05 section 7.2). */
public final class StorageException extends Exception {
    private final boolean targetKnownUnchanged;

    public StorageException(String message, Throwable cause) { this(message, cause, false); }
    public StorageException(String message, Throwable cause, boolean targetKnownUnchanged) {
        super(message, cause);
        this.targetKnownUnchanged = targetKnownUnchanged;
    }
    public String userMessage() { return getMessage(); }
    public boolean targetKnownUnchanged() { return targetKnownUnchanged; }
}
