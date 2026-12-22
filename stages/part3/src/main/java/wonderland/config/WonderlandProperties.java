package wonderland.config;

import java.nio.file.Path;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** The settings under "wonderland" in application.yml, as typed Java values. */
@ConfigurationProperties("wonderland")
public record WonderlandProperties(
        String systemPrompt,
        String embeddingModel,
        int similarityTopK,
        int chunkSize,
        int chunkOverlap,
        int chatMemoryTokenLimit,
        Path dataPath,
        Path vectorStorePath) {
}
