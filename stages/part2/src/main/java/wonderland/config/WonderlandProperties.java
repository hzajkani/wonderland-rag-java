package wonderland.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** The settings under "wonderland" in application.yml, as typed Java values. */
@ConfigurationProperties("wonderland")
public record WonderlandProperties(
        String systemPrompt,
        int chatMemoryTokenLimit) {
}
