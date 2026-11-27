package scheduler.storage;

import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import scheduler.model.Scenario;
import scheduler.model.ValidationError;

/** Strict UTF-8 scenario loading with a 1 MiB guard and atomic scenario saving. */
public final class ScenarioFileStore {
    public ScenarioLoadResult load(Path path) throws StorageException, ScenarioFormatException {
        try {
            if (Files.size(path) > 1_048_576L) { throw format("The file is larger than 1 MiB and was not opened."); }
            byte[] bytes = Files.readAllBytes(path);
            if (bytes.length > 1_048_576) { throw format("The file is larger than 1 MiB and was not opened."); }
            String text;
            try (Reader reader = new InputStreamReader(new java.io.ByteArrayInputStream(bytes),
                    StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                            .onUnmappableCharacter(CodingErrorAction.REPORT))) {
                StringBuilder decoded = new StringBuilder();
                char[] buffer = new char[4096];
                int count;
                while ((count = reader.read(buffer)) >= 0) { decoded.append(buffer, 0, count); }
                text = decoded.toString();
            }
            String name = path.getFileName().toString();
            int dot = name.lastIndexOf('.');
            if (dot > 0) { name = name.substring(0, dot); }
            return ScenarioCsvFormat.parse(text, name);
        } catch (CharacterCodingException e) { throw format("The file is not valid UTF-8 text."); }
        catch (IOException | SecurityException e) {
            throw new StorageException("Could not open \"" + path + "\": " + e.getMessage(), e, true);
        }
    }
    public void save(Scenario scenario, Path path) throws StorageException {
        AtomicFileWriter.writeString(path, ScenarioCsvFormat.serialize(scenario));
    }
    private static ScenarioFormatException format(String message) {
        return new ScenarioFormatException(List.of(new ValidationError(ValidationError.FIELD_PROCESSES, 0, message)));
    }
}
