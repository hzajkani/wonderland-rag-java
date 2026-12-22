package wonderland.engine;

import java.util.List;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.api.Advisor;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.rag.advisor.RetrievalAugmentationAdvisor;
import org.springframework.ai.rag.retrieval.search.VectorStoreDocumentRetriever;
import org.springframework.ai.session.DefaultSessionService;
import org.springframework.ai.session.InMemorySessionRepository;
import org.springframework.ai.session.SessionService;
import org.springframework.ai.session.advisor.SessionAdvisors;
import org.springframework.ai.session.compaction.TokenCountTrigger;
import org.springframework.ai.session.compaction.WindowCompactionStrategy;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.stereotype.Component;

import wonderland.config.WonderlandProperties;

/** The assembly line: puts the system prompt, the memory, the retrieval and the model together. */
@Component
public class ChatEngine {

    private static final String SESSION_ID = "console";    // one terminal, one conversation

    private final ChatClient chatClient;

    public ChatEngine(
            ChatClient.Builder chatClientBuilder,
            EmbeddingModel embeddingModel,
            DocumentIndex documentIndex,
            WonderlandProperties settings) {
        VectorStore vectorStore = documentIndex.load(
                embeddingModel, settings.vectorStorePath(), settings.chunkSize(), settings.chunkOverlap());

        this.chatClient = chatClientBuilder
                .defaultSystem(settings.systemPrompt())
                .defaultAdvisors(memory(settings.chatMemoryTokenLimit()))
                .defaultAdvisors(retrieval(vectorStore, settings.similarityTopK()))
                .build();
    }

    public String chat(String message) {
        return chatClient.prompt()
                .user(message)
                .advisors(SessionAdvisors.session(SESSION_ID))
                .call()
                .content();
    }

    /** Short-term memory: keeps only the newest messages that fit the limit. */
    private static List<Advisor> memory(int tokenLimit) {
        SessionService sessions = DefaultSessionService.builder()
                .sessionRepository(InMemorySessionRepository.builder().build())
                .build();
        return SessionAdvisors.builder(sessions)
                .compaction(
                        TokenCountTrigger.builder().threshold(tokenLimit).build(),
                        WindowCompactionStrategy.builder().tokenBudget(tokenLimit).build())
                .build();
    }

    /** Searches the chunks closest to the message and puts them into the prompt. */
    private static Advisor retrieval(VectorStore vectorStore, int topK) {
        return RetrievalAugmentationAdvisor.builder()
                .documentRetriever(VectorStoreDocumentRetriever.builder()
                        .vectorStore(vectorStore)
                        .topK(topK)
                        .build())
                .build();
    }
}
