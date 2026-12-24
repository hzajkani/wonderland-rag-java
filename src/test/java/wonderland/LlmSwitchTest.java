package wonderland;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.core.env.Environment;

class LlmSwitchTest {

    @ParameterizedTest
    @CsvSource({
            "openrouter, off, https://openrouter.ai/api/v1,   key-1,  openai/gpt-oss-120b, openai/gpt-oss-20b, 6, 0s",
            "groq,       off, https://api.groq.com/openai/v1, key-2,  openai/gpt-oss-120b, openai/gpt-oss-20b, 1, 60s",
            "openrouter, on,  http://localhost:11434/v1,      ollama, gpt-oss:20b,         gpt-oss:20b,        6, 0s",
            "groq,       on,  http://localhost:11434/v1,      ollama, gpt-oss:20b,         gpt-oss:20b,        6, 0s"})
    void decidesWhoAnswersAndWhichKeyIsSent(String provider, String localModel, String service, String key,
            String mainModel, String smallModel, String questions, String pause) {
        new ApplicationContextRunner()
                .withInitializer(new ConfigDataApplicationContextInitializer())
                .withPropertyValues("LLM_PROVIDER=" + provider, "LOCAL_MODEL=" + localModel,
                        "OPENROUTER_API_KEY=key-1", "GROQ_API_KEY=key-2")
                .run(context -> {
                    Environment settings = context.getEnvironment();
                    assertThat(settings.getProperty("spring.ai.openai.base-url")).isEqualTo(service);
                    assertThat(settings.getProperty("spring.ai.openai.api-key")).isEqualTo(key);
                    assertThat(settings.getProperty("spring.ai.openai.chat.model")).isEqualTo(mainModel);
                    assertThat(settings.getProperty("wonderland.helper-model")).isEqualTo(smallModel);
                    assertThat(settings.getProperty("wonderland.evaluation.judge-model")).isEqualTo(smallModel);
                    assertThat(settings.getProperty("wonderland.evaluation.question-limit")).isEqualTo(questions);
                    assertThat(settings.getProperty("wonderland.evaluation.pause")).isEqualTo(pause);
                });
    }

    @ParameterizedTest
    @CsvSource({
            "openruter,  off,  a key",
            "openrouter, true, a key",
            "openrouter, off,  ''"})
    void stopsAtAMistakeBeforeAQuestionIsSent(String provider, String localModel, String key) {
        ApplicationRunner start = new WonderlandApplication()
                .start(provider, localModel, key, "any model", null, null, null);

        // There is no chat here, so the program would crash if it went on
        assertThatCode(() -> start.run(new DefaultApplicationArguments())).doesNotThrowAnyException();
    }
}
