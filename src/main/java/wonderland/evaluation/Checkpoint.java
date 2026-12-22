package wonderland.evaluation;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.HashMap;
import java.util.Map;

import tools.jackson.databind.json.JsonMapper;

/** Saves every scored question right away, so that an interrupted run continues where it stopped. */
public class Checkpoint {

    private record Line(String key, ScoredSample row) {
    }

    private final JsonMapper json = new JsonMapper();
    private final Path file;
    private final Map<String, ScoredSample> finishedRows = new HashMap<>();

    public Checkpoint(Path file) throws IOException {
        this.file = file;
        if (Files.exists(file)) {
            for (String text : Files.readAllLines(file)) {
                Line line = json.readValue(text, Line.class);
                finishedRows.put(line.key(), line.row());
            }
        }
    }

    /** The row from an earlier run, or null if this question has not been scored yet. */
    public ScoredSample find(String key) {
        return finishedRows.get(key);
    }

    public void save(String key, ScoredSample row) throws IOException {
        Files.createDirectories(file.getParent());
        Files.writeString(file, json.writeValueAsString(new Line(key, row)) + "\n",
                StandardOpenOption.CREATE, StandardOpenOption.APPEND);
    }

    public void delete() throws IOException {
        Files.deleteIfExists(file);
    }
}
