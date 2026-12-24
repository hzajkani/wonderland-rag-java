package wonderland.evaluation;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.ResponseEntity;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.stereotype.Component;

/** The judge: an LLM that fills in forms. A form is a Java record, sent along as a JSON schema. */
@Component
public class Judge {

    private final ChatClient chatClient;
    private int calls;
    private int tokens;

    public Judge(ChatClient.Builder chatClientBuilder, EvaluationProperties settings) {
        this.chatClient = chatClientBuilder
                .defaultOptions(OpenAiChatOptions.builder()
                        .model(settings.judgeModel())
                        .temperature(0.0)       // the same question should get the same verdict
                        .reasoningEffort(settings.judgeReasoningEffort())
                        .maxCompletionTokens(settings.judgeMaxTokens()))
                .build();
    }

    /** Asks for one form. An answer that does not fit the schema is sent back, up to three times. */
    public <T> T fillIn(Class<T> form, String instructions) {
        ResponseEntity<ChatResponse, T> answer = chatClient.prompt()
                .user(instructions)
                .call()
                .responseEntity(form, options -> options.useProviderStructuredOutput().validateSchema());
        calls++;
        tokens += answer.response().getMetadata().getUsage().getTotalTokens();
        return answer.entity();
    }

    public int calls() {
        return calls;
    }

    public int tokens() {
        return tokens;
    }
}
