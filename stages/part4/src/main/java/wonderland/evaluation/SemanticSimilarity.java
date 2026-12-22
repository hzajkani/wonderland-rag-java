package wonderland.evaluation;

import org.springframework.ai.transformers.TransformersEmbeddingModel;
import org.springframework.ai.vectorstore.SimpleVectorStore.EmbeddingMath;
import org.springframework.stereotype.Component;

/** Measures how close two short texts are in meaning. Its model is not the product's embedding model. */
@Component
public class SemanticSimilarity {

    private final TransformersEmbeddingModel embeddingModel = new TransformersEmbeddingModel();

    public SemanticSimilarity(EvaluationProperties settings) throws Exception {
        String repository = "https://huggingface.co/" + settings.similarityModel() + "/resolve/main/";
        embeddingModel.setModelResource(repository + "onnx/model.onnx");
        embeddingModel.setTokenizerResource(repository + "tokenizer.json");
        embeddingModel.setResourceCacheDirectory(settings.similarityModelPath().toString());
        embeddingModel.afterPropertiesSet();
    }

    public double between(String one, String other) {
        return EmbeddingMath.cosineSimilarity(embeddingModel.embed(one), embeddingModel.embed(other));
    }
}
