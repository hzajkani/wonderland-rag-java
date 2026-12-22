package wonderland.engine;

import java.util.List;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.api.Advisor;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.rag.advisor.RetrievalAugmentationAdvisor;
import org.springframework.ai.rag.preretrieval.query.transformation.CompressionQueryTransformer;
import org.springframework.ai.rag.preretrieval.query.transformation.QueryTransformer;
import org.springframework.ai.rag.retrieval.search.DocumentRetriever;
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
import wonderland.models.HelperModel;
import wonderland.models.HydeEmbeddingModel;
import wonderland.models.Reranker;

/** The assembly line: puts the system prompt, the memory, the retrieval and the model together. */
@Component
public class ChatEngine {

    private static final String SESSION_ID = "console";    // one terminal, one conversation

    private final ChatClient chatClient;

    public ChatEngine(
            ChatClient.Builder chatClientBuilder,
            EmbeddingModel embeddingModel,
            DocumentIndex documentIndex,
            Reranker reranker,
            HelperModel helperModel,
            WonderlandProperties settings) {
        EmbeddingModel searchModel = settings.useHyde()
                ? new HydeEmbeddingModel(embeddingModel, helperModel)
                : embeddingModel;
        VectorStore vectorStore = documentIndex.load(
                searchModel, settings.vectorStorePath(), settings.chunkSize(), settings.chunkOverlap());
        QueryTransformer standaloneQuestion = standaloneQuestion(helperModel.chatClientBuilder());

        this.chatClient = chatClientBuilder
                .defaultSystem(settings.systemPrompt())
                .defaultAdvisors(memory(settings.chatMemoryTokenLimit(), helperModel))
                .defaultAdvisors(retrieval(standaloneQuestion, vectorStore, reranker, settings))
                .build();
    }

    public String chat(String message) {
        return chatClient.prompt()
                .user(message)
                .advisors(SessionAdvisors.session(SESSION_ID))
                .call()
                .content();
    }

    /** Summarising memory: above the limit, the helper model condenses the older half of the messages. */
    private static List<Advisor> memory(int tokenLimit, HelperModel helperModel) {
        SessionService sessions = DefaultSessionService.builder()
                .sessionRepository(InMemorySessionRepository.builder().build())
                .build();
        return SessionAdvisors.builder(sessions)
                .compaction(
                        TokenCountTrigger.builder().threshold(tokenLimit).build(),
                        WindowCompactionStrategy.builder()
                                .tokenBudget(tokenLimit / 2)
                                .summarizer(helperModel.summarizer())
                                .build())
                .build();
    }

    /** Turns a follow-up like "and what did he say next?" into a question that can be searched on its own. */
    private static QueryTransformer standaloneQuestion(ChatClient.Builder chatClientBuilder) {
        QueryTransformer condenser = CompressionQueryTransformer.builder()
                .chatClientBuilder(chatClientBuilder)
                .build();
        return query -> query.history().stream().anyMatch(AssistantMessage.class::isInstance)
                ? condenser.transform(query)
                : query;    // nothing has been said yet, so there is nothing to add
    }

    /** Two stages: a wide vector search, then the reranker keeps the best chunks for the prompt. */
    private static Advisor retrieval(
            QueryTransformer standaloneQuestion,
            VectorStore vectorStore,
            Reranker reranker,
            WonderlandProperties settings) {
        DocumentRetriever vectorSearch = VectorStoreDocumentRetriever.builder()
                .vectorStore(vectorStore)
                .topK(settings.similarityTopK())
                .build();
        return RetrievalAugmentationAdvisor.builder()
                .queryTransformers(standaloneQuestion)
                .documentRetriever(query ->
                        reranker.rerank(query.text(), vectorSearch.retrieve(query), settings.rerankerTopN()))
                .build();
    }
}
