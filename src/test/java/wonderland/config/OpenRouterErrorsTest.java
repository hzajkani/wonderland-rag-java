package wonderland.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicInteger;

import com.openai.errors.OpenAIServiceException;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.model.openai.autoconfigure.OpenAiChatAutoConfiguration;
import org.springframework.ai.model.tool.autoconfigure.ToolCallingAutoConfiguration;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

/** Talks to a small server on this computer that answers like OpenRouter, always with the status 200. */
class OpenRouterErrorsTest {

    static final String ANSWER = """
            {"id": "1", "object": "chat.completion", "created": 1, "model": "m", "choices": [
              {"index": 0, "finish_reason": "stop", "message": {"role": "assistant", "content": "Grüße, “Alice”"}}]}""";

    /** Every provider has failed: there is an error, but no answer. */
    static final String ERROR = """
            {"id": "1", "error": {"code": %d, "message": "Provider disconnected", "metadata": {}}}""";

    /** The provider has failed in the middle of the answer. */
    static final String CUT = """
            {"id": "1", "object": "chat.completion", "created": 1, "model": "m", "choices": [
              {"index": 0, "finish_reason": "error", "error": {"code": 502, "message": "Provider disconnected"},
               "message": {"role": "assistant", "content": "Grüße, “Al"}}]}""";

    HttpServer server;
    String[] answers;
    AtomicInteger requests = new AtomicInteger();

    @BeforeEach
    void startTheServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", exchange -> {
            exchange.getRequestBody().readAllBytes();
            byte[] answer = answers[Math.min(requests.getAndIncrement(), answers.length - 1)]
                    .getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, answer.length);
            try (OutputStream body = exchange.getResponseBody()) {
                body.write(answer);
            }
        });
        server.start();
    }

    @AfterEach
    void stopTheServer() {
        server.stop(0);
    }

    private String askTheModel(String... answers) {
        this.answers = answers;
        String[] text = new String[1];
        new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(
                        ToolCallingAutoConfiguration.class, OpenAiChatAutoConfiguration.class))
                .withUserConfiguration(OpenRouterErrors.class)
                .withPropertyValues("spring.ai.openai.api-key=any", "spring.ai.openai.max-retries=1",
                        "spring.ai.openai.base-url=http://localhost:" + server.getAddress().getPort())
                .run(context -> text[0] = context.getBean(ChatModel.class).call("Hello"));
        return text[0];
    }

    @Test
    void anAnswerStaysAsItIs() {
        assertThat(askTheModel(ANSWER)).isEqualTo("Grüße, “Alice”");
        assertThat(requests).hasValue(1);
    }

    @Test
    void aFailureOfTheProviderIsTriedAgain() {
        assertThat(askTheModel(ERROR.formatted(502), ANSWER)).isEqualTo("Grüße, “Alice”");
        assertThat(requests).hasValue(2);
    }

    @Test
    void halfAnAnswerIsAFailureToo() {
        assertThat(askTheModel(CUT, ANSWER)).isEqualTo("Grüße, “Alice”");
        assertThat(requests).hasValue(2);
    }

    @Test
    void theRealReasonIsReportedIfTryingAgainDoesNotHelp() {
        assertThatThrownBy(() -> askTheModel(ERROR.formatted(429)))
                .isInstanceOfSatisfying(OpenAIServiceException.class,
                        failure -> assertThat(failure.statusCode()).isEqualTo(429))
                .hasMessage("429: Provider disconnected");
        assertThat(requests).hasValue(2);
    }

    @Test
    void aFailureThatWouldComeAgainIsReportedAtOnce() {
        assertThatThrownBy(() -> askTheModel(ERROR.formatted(403))).hasMessage("403: Provider disconnected");
        assertThat(requests).hasValue(1);
    }
}
