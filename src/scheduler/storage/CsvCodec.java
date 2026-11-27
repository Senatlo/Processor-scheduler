package scheduler.storage;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** The documented one-physical-line CSV dialect; embedded record separators are rejected. */
public final class CsvCodec {
    private CsvCodec() { }

    public static List<String> parseLine(String line) throws CsvFormatException {
        Objects.requireNonNull(line, "line");
        if (line.indexOf('\r') >= 0 || line.indexOf('\n') >= 0) {
            throw new CsvFormatException("line breaks inside values are not supported");
        }
        List<String> values = new ArrayList<>();
        int position = 0;
        while (true) {
            while (position < line.length() && Character.isWhitespace(line.charAt(position))) { position++; }
            StringBuilder value = new StringBuilder();
            if (position < line.length() && line.charAt(position) == '"') {
                position++;
                boolean closed = false;
                while (position < line.length()) {
                    char c = line.charAt(position++);
                    if (c != '"') { value.append(c); }
                    else if (position < line.length() && line.charAt(position) == '"') {
                        value.append('"'); position++;
                    } else { closed = true; break; }
                }
                if (!closed) { throw new CsvFormatException("unterminated quoted value"); }
                while (position < line.length() && Character.isWhitespace(line.charAt(position))) { position++; }
                if (position < line.length() && line.charAt(position) != ',') {
                    throw new CsvFormatException("unexpected character after quoted value");
                }
                values.add(value.toString());
            } else {
                while (position < line.length() && line.charAt(position) != ',') {
                    char c = line.charAt(position++);
                    if (c == '"') { throw new CsvFormatException("unexpected quote in unquoted value"); }
                    value.append(c);
                }
                values.add(value.toString().trim());
            }
            if (position == line.length()) { return List.copyOf(values); }
            position++;
        }
    }

    public static String formatRow(List<String> fields) {
        List<String> encoded = new ArrayList<>();
        for (String field : fields) {
            Objects.requireNonNull(field, "field");
            if (field.indexOf('\r') >= 0 || field.indexOf('\n') >= 0) {
                throw new IllegalArgumentException("Line breaks inside CSV values are not supported");
            }
            boolean quoted = field.contains(",") || field.contains("\"") || !field.equals(field.trim());
            encoded.add(quoted ? "\"" + field.replace("\"", "\"\"") + "\"" : field);
        }
        return String.join(",", encoded);
    }
}
