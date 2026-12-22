package wonderland.models;

import org.springframework.ai.document.Document;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.embedding.EmbeddingRequest;
import org.springframework.ai.embedding.EmbeddingResponse;

/**
 * HyDE: the helper LLM writes a hypothetical answer, and the search uses the average of its vector
 * and the vector of the question. Documents are embedded as always, so the index does not change.
 */
public class HydeEmbeddingModel implements EmbeddingModel {

    private static final String PROMPT = """
            Please write a passage to answer the question.
            Try to include as many key details as possible.

            Question: %s

            Passage:""";

    private final EmbeddingModel embeddingModel;
    private final HelperModel helperModel;

    public HydeEmbeddingModel(EmbeddingModel embeddingModel, HelperModel helperModel) {
        this.embeddingModel = embeddingModel;
        this.helperModel = helperModel;
    }

    /** The vector store calls this method for the question. */
    @Override
    public float[] embed(String question) {
        String passage = helperModel.write(PROMPT.formatted(question));
        return average(embeddingModel.embed(passage), embeddingModel.embed(question));
    }

    /** The vector store calls this method for every chunk. */
    @Override
    public float[] embed(Document chunk) {
        return embeddingModel.embed(chunk);
    }

    @Override
    public EmbeddingResponse call(EmbeddingRequest request) {
        return embeddingModel.call(request);
    }

    /** Without this method Spring AI would embed a test text, and the helper LLM would write about it. */
    @Override
    public int dimensions() {
        return embeddingModel.dimensions();
    }

    private static float[] average(float[] one, float[] other) {
        float[] average = new float[one.length];
        for (int i = 0; i < average.length; i++) {
            average[i] = (one[i] + other[i]) / 2;
        }
        return average;
    }
}
