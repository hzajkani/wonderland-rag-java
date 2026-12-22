package wonderland;

import java.nio.file.Path;
import java.time.Duration;
import java.util.List;

import wonderland.config.WonderlandProperties;
import wonderland.evaluation.EvaluationProperties;
import wonderland.evaluation.EvaluationProperties.ChunkingConfig;
import wonderland.evaluation.EvaluationProperties.Question;
import wonderland.evaluation.EvaluationProperties.RerankerConfig;

/** Settings for the tests; every path is below one temporary folder. */
public class TestSettings {

    public static WonderlandProperties product(Path folder, int memoryLimit, boolean useHyde) {
        return new WonderlandProperties(
                "Answer from the context.", "helper-model", "test/embedding", 10, 60, 10,
                "test/reranker", 2, useHyde, memoryLimit,
                folder.resolve("data"), folder.resolve("vector_store"), folder.resolve("reranker_model"));
    }

    public static EvaluationProperties lab(Path folder, List<String> metrics, List<Question> questions) {
        return new EvaluationProperties(
                "judge-model", "low", 1000, "test/similarity", metrics, 100, Duration.ZERO, 2,
                List.of(new ChunkingConfig(60, 10)), List.of(new RerankerConfig(10, 2)), new RerankerConfig(10, 2),
                folder.resolve("results"), folder.resolve("indexes"), folder.resolve("similarity_model"), questions);
    }
}
