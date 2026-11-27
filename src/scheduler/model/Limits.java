package scheduler.model;

/**
 * Input limits and the shared rule predicates (DES-02 §2.2). The values are owned by SRS §3.4.
 * The record constructors and {@code ScenarioValidator} both use these predicates, so each rule is defined once.
 */
public final class Limits {

    public static final int MAX_PROCESSES = 100;
    public static final int MAX_ARRIVAL = 10000;
    public static final int MIN_BURST = 1;
    public static final int MAX_BURST = 1000;
    public static final int MIN_QUANTUM = 1;
    public static final int MAX_QUANTUM = 1000;
    public static final int MAX_PROCESS_SLICES = 10000;
    public static final int MAX_ID_LENGTH = 16;
    public static final int MAX_NAME_LENGTH = 60;
    public static final int DEFAULT_QUANTUM = 2;
    public static final String DEFAULT_NAME = "Untitled";

    private Limits() {
    }

    /** FR-VAL-01: 1–16 characters, each an ASCII letter, an ASCII digit, '_' or '-'. */
    public static boolean isValidId(String id) {
        if (id == null || id.isEmpty() || id.length() > MAX_ID_LENGTH) {
            return false;
        }
        for (int i = 0; i < id.length(); i++) {
            if (!isIdCharacter(id.charAt(i))) {
                return false;
            }
        }
        return true;
    }

    /** FR-PM-07: 1–60 Unicode code points and no control characters. */
    public static boolean isValidName(String name) {
        if (name == null || name.isEmpty()) {
            return false;
        }
        if (name.codePointCount(0, name.length()) > MAX_NAME_LENGTH) {
            return false;
        }
        return name.codePoints().noneMatch(Character::isISOControl);
    }

    /** FR-VAL-03: a whole number from 0 to 10000. */
    public static boolean isValidArrival(int arrival) {
        return arrival >= 0 && arrival <= MAX_ARRIVAL;
    }

    /** FR-VAL-04: a whole number from 1 to 1000. */
    public static boolean isValidBurst(int burst) {
        return burst >= MIN_BURST && burst <= MAX_BURST;
    }

    /** FR-VAL-05: a whole number from 1 to 1000. */
    public static boolean isValidQuantum(int quantum) {
        return quantum >= MIN_QUANTUM && quantum <= MAX_QUANTUM;
    }

    private static boolean isIdCharacter(char c) {
        return (c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '_' || c == '-';
    }
}
