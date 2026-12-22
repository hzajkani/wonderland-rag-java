package wonderland.evaluation;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.springframework.stereotype.Component;
import tools.jackson.dataformat.csv.CsvMapper;
import tools.jackson.dataformat.csv.CsvSchema;

/** Writes two CSV files per stage: every question in detail, and a summary per configuration. */
@Component
public class ResultFiles {

    private final Path folder;

    public ResultFiles(EvaluationProperties settings) {
        this.folder = settings.resultsPath();
    }

    public void save(String stage, List<ScoredSample> rows) throws IOException {
        Files.createDirectories(folder);
        String time = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss"));
        write(stage + "_detailed_" + time + ".csv", rows.stream().map(ResultFiles::details).toList());
        write(stage + "_summary_" + time + ".csv", summary(rows));
    }

    /** Prints the newest summary of a stage as a table. */
    public void printSummary(String stage) throws IOException {
        try (Stream<Path> files = Files.list(folder)) {
            Path newest = files
                    .filter(file -> file.getFileName().toString().startsWith(stage + "_summary_"))
                    .max(Comparator.naturalOrder())
                    .orElseThrow(() -> new IllegalStateException("No results yet for stage: " + stage));
            List<String> lines = Files.readAllLines(newest);
            String[] header = lines.getFirst().split(",");
            IO.println("\n" + newest.getFileName());
            for (String line : lines) {
                String[] cells = line.split(",");
                StringBuilder text = new StringBuilder();
                for (int i = 0; i < header.length; i++) {
                    text.append(String.format("%" + (header[i].length() + 2) + "s", cells[i]));
                }
                IO.println(text);
            }
        }
    }

    private static Map<String, Object> details(ScoredSample row) {
        Map<String, Object> columns = new LinkedHashMap<>(row.parameters());
        columns.put("question", row.sample().question());
        columns.put("response", row.sample().response());
        columns.put("contexts", String.join("\n----------\n", row.sample().contexts()));
        columns.put("reference", row.sample().reference());
        columns.putAll(row.scores());
        return columns;
    }

    /** One line per configuration, with the average of every metric. NaN is left out. */
    static List<Map<String, Object>> summary(List<ScoredSample> rows) {
        Map<Map<String, Object>, List<ScoredSample>> configurations = rows.stream()
                .collect(Collectors.groupingBy(ScoredSample::parameters, LinkedHashMap::new, Collectors.toList()));

        List<Map<String, Object>> lines = new ArrayList<>();
        configurations.forEach((parameters, samples) -> {
            Map<String, Double> averages = new LinkedHashMap<>();
            for (String metric : samples.getFirst().scores().keySet()) {
                averages.put(metric, average(samples.stream().map(sample -> sample.scores().get(metric)).toList()));
            }
            Map<String, Object> line = new LinkedHashMap<>(parameters);
            line.put("questions", samples.size());
            line.putAll(averages);
            line.put("mean", average(List.copyOf(averages.values())));
            lines.add(line);
        });
        return lines;
    }

    private static double average(List<Double> scores) {
        double average = scores.stream().filter(score -> !score.isNaN())
                .mapToDouble(Double::doubleValue).average().orElse(Double.NaN);
        return Double.isNaN(average) ? average : Math.round(average * 100) / 100.0;
    }

    private void write(String fileName, List<Map<String, Object>> rows) {
        CsvSchema.Builder columns = CsvSchema.builder();
        rows.getFirst().keySet().forEach(columns::addColumn);
        Path file = folder.resolve(fileName);
        new CsvMapper().writer(columns.build().withHeader()).writeValue(file.toFile(), rows);
        IO.println("Saved " + file);
    }
}
