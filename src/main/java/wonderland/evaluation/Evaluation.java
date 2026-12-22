package wonderland.evaluation;

import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.rag.retrieval.search.DocumentRetriever;
import org.springframework.ai.rag.retrieval.search.VectorStoreDocumentRetriever;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

import wonderland.config.WonderlandProperties;
import wonderland.engine.DocumentIndex;
import wonderland.evaluation.EvaluationProperties.RerankerConfig;
import wonderland.models.HelperModel;
import wonderland.models.HydeEmbeddingModel;
import wonderland.models.Reranker;

/** The stages of the evaluation lab. A stage lists the systems to compare; the runner does the rest. */
@Component
public class Evaluation {

    private final EmbeddingModel embeddingModel;
    private final DocumentIndex documentIndex;
    private final ObjectProvider<Reranker> reranker;    // loaded only by the stages that use it
    private final HelperModel helperModel;
    private final ExperimentRunner runner;
    private final WonderlandProperties product;
    private final EvaluationProperties lab;

    public Evaluation(
            EmbeddingModel embeddingModel,
            DocumentIndex documentIndex,
            ObjectProvider<Reranker> reranker,
            HelperModel helperModel,
            ExperimentRunner runner,
            WonderlandProperties product,
            EvaluationProperties lab) {
        this.embeddingModel = embeddingModel;
        this.documentIndex = documentIndex;
        this.reranker = reranker;
        this.helperModel = helperModel;
        this.runner = runner;
        this.product = product;
        this.lab = lab;
    }

    public void run(String stage) throws Exception {
        List<Experiment> experiments = switch (stage) {
            case "baseline" -> baseline();
            case "chunking" -> chunking();
            case "reranker" -> reranking();
            case "hyde" -> hyde();
            default -> throw new IllegalArgumentException("Unknown evaluation stage: " + stage);
        };
        runner.run(stage, experiments);
    }

    /** Stage 1: the simple pipeline with the current settings. Every later stage is compared with it. */
    private List<Experiment> baseline() {
        return List.of(simplePipeline(product.chunkSize(), product.chunkOverlap()));
    }

    /** Stage 2: the same pipeline with chunks of different sizes. Every size gets its own index. */
    private List<Experiment> chunking() {
        return lab.chunkingConfigs().stream()
                .map(config -> simplePipeline(config.chunkSize(), config.chunkOverlap()))
                .toList();
    }

    /** Stage 3: a wide vector search, then the reranker picks the best chunks. */
    private List<Experiment> reranking() {
        VectorStore index = index(product.chunkSize(), product.chunkOverlap());
        return lab.rerankerConfigs().stream()
                .map(config -> new Experiment(
                        Map.of("retriever_k", config.retrieverK(), "reranker_n", config.rerankerN()),
                        reranked(vectorSearch(index, config.retrieverK()), config.rerankerN())))
                .toList();
    }

    /** Stage 4: the best pipeline so far, without and with a hypothetical answer in the search. */
    private List<Experiment> hyde() {
        RerankerConfig best = lab.bestRerankerConfig();
        return Stream.of(false, true)
                .map(useHyde -> {
                    EmbeddingModel searchModel = useHyde
                            ? new HydeEmbeddingModel(embeddingModel, helperModel)
                            : embeddingModel;
                    VectorStore index = documentIndex.load(
                            searchModel, lab.vectorStoresPath(), product.chunkSize(), product.chunkOverlap());
                    return new Experiment(
                            Map.of("use_hyde", useHyde,
                                    "retriever_k", best.retrieverK(), "reranker_n", best.rerankerN()),
                            reranked(vectorSearch(index, best.retrieverK()), best.rerankerN()));
                })
                .toList();
    }

    private DocumentRetriever reranked(DocumentRetriever search, int topN) {
        return query -> reranker.getObject().rerank(query.text(), search.retrieve(query), topN);
    }

    private Experiment simplePipeline(int chunkSize, int chunkOverlap) {
        return new Experiment(
                Map.of("chunk_size", chunkSize, "overlap", chunkOverlap, "top_k", lab.baselineTopK()),
                vectorSearch(index(chunkSize, chunkOverlap), lab.baselineTopK()));
    }

    /** The lab has its own folder for indexes; the product's index stays untouched. */
    private VectorStore index(int chunkSize, int chunkOverlap) {
        return documentIndex.load(embeddingModel, lab.vectorStoresPath(), chunkSize, chunkOverlap);
    }

    private static DocumentRetriever vectorSearch(VectorStore index, int topK) {
        return VectorStoreDocumentRetriever.builder().vectorStore(index).topK(topK).build();
    }
}
