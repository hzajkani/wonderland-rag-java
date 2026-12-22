package wonderland.models;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.session.compaction.ChatModelSummarizer;
import org.springframework.ai.session.compaction.CompactionSummarizer;
import org.springframework.stereotype.Component;

import wonderland.config.WonderlandProperties;

/** The helper LLM: the same connection and settings as the main model, but another model name. */
@Component
public class HelperModel {

    private final ChatModel chatModel;
    private final ChatOptions options;

    public HelperModel(ChatModel chatModel, WonderlandProperties settings) {
        this.chatModel = chatModel;
        this.options = chatModel.getOptions().mutate().model(settings.helperModel()).build();
    }

    /** One prompt, one text. */
    public String write(String prompt) {
        return chatModel.call(new Prompt(prompt, options)).getResult().getOutput().getText();
    }

    /** For the parts of Spring AI that want to talk to the model themselves. */
    public ChatClient.Builder chatClientBuilder() {
        return ChatClient.builder(chatModel).defaultOptions(options.mutate());
    }

    /** Condenses old messages into a summary, for the memory of the conversation. */
    public CompactionSummarizer summarizer() {
        return ChatModelSummarizer.builder(chatModel).chatOptions(options).build();
    }
}
