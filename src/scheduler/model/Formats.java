package scheduler.model;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Objects;

/**
 * The only place where numbers and timestamps become text (NFR-LOC-01; DES-05 §1.2). Output is always
 * {@code Locale.ROOT}: ASCII digits and '.' as the decimal separator, whatever the system locale.
 */
public final class Formats {

    // DES-05 §1.2: seconds are always printed, and "xxx" prints +00:00 instead of Z.
    private static final DateTimeFormatter TIMESTAMP =
            DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH:mm:ssxxx", Locale.ROOT);
    private static final DateTimeFormatter LOG_TIMESTAMP =
            DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH:mm:ss.SSSxxx", Locale.ROOT);

    private Formats() {
    }

    /** Illustrative CPU lesson address; fixed ASCII hexadecimal rather than a host memory address. */
    public static String address(int value) {
        if (value < 0) { throw new IllegalArgumentException("Address must be nonnegative"); }
        return String.format(Locale.ROOT, "0x%06X", value);
    }

    /** Two decimals, rounded half-up, for example {@code 7.33}. */
    public static String decimal2(double value) {
        return fixed(value, 2);
    }

    /** Three decimals, rounded half-up, for example {@code 0.300}. */
    public static String decimal3(double value) {
        return fixed(value, 3);
    }

    /** Four decimals, rounded half-up, for example {@code 7.3333}. */
    public static String decimal4(double value) {
        return fixed(value, 4);
    }

    /** A percentage with two decimals and a space before the sign, for example {@code 100.00 %}. */
    public static String percent2(double value) {
        return fixed(value, 2) + " %";
    }

    /** File timestamp, for example {@code 2026-10-16T19:30:00+03:00}. */
    public static String timestamp(OffsetDateTime time) {
        return TIMESTAMP.format(Objects.requireNonNull(time, "time"));
    }

    /** Log timestamp with milliseconds, for example {@code 2026-10-16T19:30:00.042+03:00}. */
    public static String logTimestamp(OffsetDateTime time) {
        return LOG_TIMESTAMP.format(Objects.requireNonNull(time, "time"));
    }

    private static String fixed(double value, int scale) {
        if (!Double.isFinite(value)) {
            throw new IllegalArgumentException("Cannot format a non-finite number: " + value);
        }
        // BigDecimal.valueOf uses the shortest decimal form of the double, so an exact value such as
        // 107/40 = 2.675 rounds half-up to 2.68 instead of following its binary approximation (DES-03 §5.2).
        return BigDecimal.valueOf(value).setScale(scale, RoundingMode.HALF_UP).toPlainString();
    }
}
