package wonderland.evaluation;

import java.nio.file.Path;
import java.time.Duration;
import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** The settings in evaluation.yml, as typed Java values. */
@ConfigurationProperties("wonderland.evaluation")
public record EvaluationProperties(
        String judgeModel,
        String judgeReasoningEffort,
        int judgeMaxTokens,
        String similarityModel,
        List<String> metrics,
        int questionLimit,
        Duration pause,
        int baselineTopK,
        List<ChunkingConfig> chunkingConfigs,
        List<RerankerConfig> rerankerConfigs,
        RerankerConfig bestRerankerConfig,
        Path resultsPath,
        Path vectorStoresPath,
        Path similarityModelPath,
        List<Question> questions) {

    /** A test question with the correct and complete answer that a human wrote. */
    public record Question(String question, String reference) {
    }

    public record ChunkingConfig(int chunkSize, int chunkOverlap) {
    }

    public record RerankerConfig(int retrieverK, int rerankerN) {
    }
}
