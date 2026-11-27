package scheduler.model;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Locale;

import scheduler.testing.Check;
import scheduler.testing.TestSuite;

/** QA-02 §5.7: {@link Formats} output under an ar-SA default locale, which is restored afterwards. */
public final class FormatsTest implements TestSuite {

    @Override
    public String name() {
        return "FormatsTest";
    }

    @Override
    public List<Test> tests() {
        return List.of(
                new Test("UNIT formats: decimals use Locale.ROOT digits under an ar-SA default locale",
                        () -> underArabicLocale(FormatsTest::decimals)),
                new Test("UNIT formats: half-up rounding applies to the exact decimal value",
                        () -> underArabicLocale(FormatsTest::halfUp)),
                new Test("UNIT formats: timestamps always show seconds and a numeric offset",
                        () -> underArabicLocale(FormatsTest::timestamps)),
                new Test("UNIT formats: non-finite numbers are rejected", FormatsTest::nonFinite));
    }

    private static void decimals() {
        Check.equal("7.33", Formats.decimal2(22.0 / 3), "decimal2(22/3)");
        Check.equal("7.3333", Formats.decimal4(22.0 / 3), "decimal4(22/3)");
        Check.equal("6.67", Formats.decimal2(20.0 / 3), "decimal2(20/3)");
        Check.equal("6.6667", Formats.decimal4(20.0 / 3), "decimal4(20/3)");
        Check.equal("3.33", Formats.decimal2(10.0 / 3), "decimal2(10/3)");
        Check.equal("0.300", Formats.decimal3(3.0 / 10), "decimal3(3/10)");
        Check.equal("0.2000", Formats.decimal4(2.0 / 10), "decimal4(2/10)");
        Check.equal("100.00 %", Formats.percent2(100.0), "percent2(100)");
        Check.equal("50.00 %", Formats.percent2(50.0), "percent2(50)");
    }

    private static void halfUp() {
        Check.equal("2.68", Formats.decimal2(107.0 / 40), "decimal2(107/40) where 107/40 = 2.675");
        Check.equal("0.13", Formats.decimal2(1.0 / 8), "decimal2(1/8) where 1/8 = 0.125");
    }

    private static void timestamps() {
        OffsetDateTime riyadh = OffsetDateTime.of(2026, 10, 16, 19, 30, 0, 0, ZoneOffset.ofHours(3));
        Check.equal("2026-10-16T19:30:00+03:00", Formats.timestamp(riyadh), "timestamp with +03:00");
        OffsetDateTime utc = OffsetDateTime.of(2026, 10, 16, 19, 30, 0, 0, ZoneOffset.UTC);
        Check.equal("2026-10-16T19:30:00+00:00", Formats.timestamp(utc), "timestamp with +00:00, never Z");
        OffsetDateTime withMillis = OffsetDateTime.of(2026, 10, 16, 19, 30, 0, 42_000_000, ZoneOffset.ofHours(3));
        Check.equal("2026-10-16T19:30:00.042+03:00", Formats.logTimestamp(withMillis), "log timestamp");
    }

    private static void nonFinite() {
        Check.throwsType(IllegalArgumentException.class, () -> Formats.decimal2(Double.NaN), "NaN");
        Check.throwsType(IllegalArgumentException.class, () -> Formats.percent2(Double.POSITIVE_INFINITY),
                "infinity");
    }

    /** Runs {@code action} with ar-SA as every default locale, then restores the previous defaults. */
    private static void underArabicLocale(Check.Action action) throws Exception {
        Locale saved = Locale.getDefault();
        Locale savedDisplay = Locale.getDefault(Locale.Category.DISPLAY);
        Locale savedFormat = Locale.getDefault(Locale.Category.FORMAT);
        try {
            Locale.setDefault(Locale.forLanguageTag("ar-SA"));
            action.run();
        } finally {
            Locale.setDefault(saved);
            Locale.setDefault(Locale.Category.DISPLAY, savedDisplay);
            Locale.setDefault(Locale.Category.FORMAT, savedFormat);
        }
    }
}
