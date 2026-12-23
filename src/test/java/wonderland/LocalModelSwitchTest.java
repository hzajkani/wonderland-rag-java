package wonderland;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.core.env.Environment;

class LocalModelSwitchTest {

    @ParameterizedTest
    @CsvSource({
            "on,  http://localhost:11434/v1,      gpt-oss:20b,         gpt-oss:20b",
            "off, https://api.groq.com/openai/v1, openai/gpt-oss-120b, openai/gpt-oss-20b"})
    void decidesWhoAnswers(String localModel, String service, String mainModel, String smallModel) {
        new ApplicationContextRunner()
                .withInitializer(new ConfigDataApplicationContextInitializer())
                .withPropertyValues("LOCAL_MODEL=" + localModel)
                .run(context -> {
                    Environment settings = context.getEnvironment();
                    assertThat(settings.getProperty("spring.ai.openai.base-url")).isEqualTo(service);
                    assertThat(settings.getProperty("spring.ai.openai.chat.model")).isEqualTo(mainModel);
                    assertThat(settings.getProperty("wonderland.helper-model")).isEqualTo(smallModel);
                    assertThat(settings.getProperty("wonderland.evaluation.judge-model")).isEqualTo(smallModel);
                });
    }

    @Test
    void stopsAtAnyOtherValueBeforeAQuestionIsSent() {
        ApplicationRunner start = new WonderlandApplication().start("true", "any model", null, null, null);

        // There is no chat here, so the program would crash if it went on
        assertThatCode(() -> start.run(new DefaultApplicationArguments())).doesNotThrowAnyException();
    }
}
