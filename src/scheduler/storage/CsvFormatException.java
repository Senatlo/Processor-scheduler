package scheduler.storage;

/** A malformed single-line CSV record (DES-05 section 1.3). */
public final class CsvFormatException extends Exception {
    public CsvFormatException(String message) { super(message); }
}
