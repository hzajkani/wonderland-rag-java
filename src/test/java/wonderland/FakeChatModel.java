package wonderland;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.metadata.ChatResponseMetadata;
import org.springframework.ai.chat.metadata.DefaultUsage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.openai.OpenAiChatOptions;

/** Stands in for the LLM: answers with a function and remembers every prompt it was sent. */
public class FakeChatModel implements ChatModel {

    public final List<Prompt> prompts = new ArrayList<>();
    public Double temperature;
    private final Function<Prompt, String> answers;

    public FakeChatModel(Function<Prompt, String> answers) {
        this.answers = answers;
    }

    @Override
    public ChatResponse call(Prompt prompt) {
        prompts.add(prompt);
        return new ChatResponse(
                List.of(new Generation(new AssistantMessage(answers.apply(prompt)))),
                ChatResponseMetadata.builder().usage(new DefaultUsage(100, 20)).build());
    }

    @Override
    public ChatOptions getOptions() {
        return OpenAiChatOptions.builder().model("main-model").temperature(temperature).build();
    }

    /** The prompts that were sent to one model name. */
    public List<Prompt> promptsTo(String model) {
        return prompts.stream().filter(prompt -> prompt.getOptions().getModel().equals(model)).toList();
    }
}
