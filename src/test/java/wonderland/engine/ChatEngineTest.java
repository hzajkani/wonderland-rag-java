package wonderland.engine;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.document.Document;

import wonderland.FakeChatModel;
import wonderland.FakeEmbeddingModel;
import wonderland.TestSettings;
import wonderland.config.WonderlandProperties;
import wonderland.models.HelperModel;
import wonderland.models.Reranker;

class ChatEngineTest {

    /** One index for all tests; the engines load it from disk. */
    @TempDir
    static Path folder;

    @BeforeAll
    static void createIndex() throws IOException {
        Files.createDirectories(folder.resolve("data"));
        Files.writeString(folder.resolve("data/story.txt"),
                "The Caterpillar asked who are you. ".repeat(20) + "The Hatter drank his tea. ".repeat(20));
        WonderlandProperties settings = TestSettings.product(folder, 2000, false);
        new DocumentIndex(settings).load(new FakeEmbeddingModel(), settings.vectorStorePath(),
                settings.chunkSize(), settings.chunkOverlap());
    }

    /** The helper has three jobs; the text of the prompt says which one. */
    FakeChatModel model = new FakeChatModel(prompt -> {
        String text = prompt.getContents();
        if (text.contains("Standalone query:")) {
            return "What did the Caterpillar say to Alice?";
        }
        if (text.contains("conversation summarizer")) {
            return "SUMMARY of the old messages";
        }
        return text.contains("Please write a passage") ? "A hypothetical passage" : "An answer";
    });
    List<String> rerankedQuestions = new ArrayList<>();

    private ChatEngine engine(int memoryLimit, boolean useHyde) {
        WonderlandProperties settings = TestSettings.product(folder, memoryLimit, useHyde);
        Reranker reranker = mock(Reranker.class);
        when(reranker.rerank(any(), any(), anyInt())).thenAnswer(call -> {
            rerankedQuestions.add(call.getArgument(0));
            List<Document> candidates = call.getArgument(1);
            return candidates.subList(0, call.getArgument(2));
        });
        return new ChatEngine(ChatClient.builder(model), new FakeEmbeddingModel(), new DocumentIndex(settings),
                reranker, new HelperModel(model, settings), settings);
    }

    private String lastPrompt() {
        List<Prompt> prompts = model.promptsTo("main-model");
        return prompts.getLast().getContents();
    }

    @Test
    void theFirstMessageIsSearchedAsItIs() {
        engine(2000, false).chat("Who is the Caterpillar?");

        assertThat(rerankedQuestions).containsExactly("Who is the Caterpillar?");
        assertThat(model.promptsTo("helper-model")).isEmpty();
        assertThat(lastPrompt()).contains("Answer from the context.", "The Caterpillar asked who are you.");
    }

    @Test
    void aFollowUpIsSearchedAndRerankedAsAStandaloneQuestion() {
        ChatEngine engine = engine(2000, false);
        engine.chat("Who is the Caterpillar?");
        engine.chat("And what did he say to her?");

        assertThat(rerankedQuestions).containsExactly(
                "Who is the Caterpillar?", "What did the Caterpillar say to Alice?");
        // The model that answers still sees the history and the message as it was typed
        assertThat(lastPrompt()).contains("Who is the Caterpillar?", "An answer", "And what did he say to her?");
    }

    @Test
    void theChunksOfOldQuestionsAreNotKeptInTheMemory() {
        ChatEngine engine = engine(2000, false);
        engine.chat("Who is the Caterpillar?");
        engine.chat("And what did he say to her?");

        assertThat(lastPrompt().split("Context information is below", -1)).hasSize(2);
    }

    @Test
    void aboveTheLimitOldMessagesBecomeASummaryAndTheNewestTurnStays() {
        ChatEngine engine = engine(50, false);
        engine.chat("Message one. ".repeat(30));
        engine.chat("Message two. ".repeat(30));
        engine.chat("Message three.");

        assertThat(lastPrompt())
                .contains("SUMMARY of the old messages", "Message two.", "Message three.")
                .doesNotContain("Message one.");
    }

    @Test
    void hydeAsksTheHelperForAPassageButTheRerankerSeesTheRealQuestion() {
        engine(2000, true).chat("Who is the Caterpillar?");

        assertThat(model.promptsTo("helper-model")).singleElement()
                .satisfies(prompt -> assertThat(prompt.getContents()).contains("Question: Who is the Caterpillar?"));
        assertThat(rerankedQuestions).containsExactly("Who is the Caterpillar?");
        assertThat(lastPrompt()).doesNotContain("A hypothetical passage");
    }
}
