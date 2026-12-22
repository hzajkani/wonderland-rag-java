package wonderland.models;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import ai.djl.huggingface.tokenizers.Encoding;
import ai.djl.huggingface.tokenizers.HuggingFaceTokenizer;
import ai.djl.util.PairList;
import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtException;
import ai.onnxruntime.OrtSession;
import org.springframework.ai.document.Document;
import org.springframework.ai.transformers.ResourceCacheService;
import org.springframework.stereotype.Component;

import wonderland.config.WonderlandProperties;

/** A cross-encoder: reads the question and a chunk together and scores how well they fit. */
@Component
public class Reranker {

    private final OrtEnvironment environment = OrtEnvironment.getEnvironment();
    private final HuggingFaceTokenizer tokenizer;
    private final OrtSession session;

    /** Downloads the model from Hugging Face the first time, like the embedding model. */
    public Reranker(WonderlandProperties settings) throws Exception {
        String repository = "https://huggingface.co/" + settings.rerankerModel() + "/resolve/main/";
        ResourceCacheService files = new ResourceCacheService(settings.rerankerModelPath().toFile());

        this.tokenizer = HuggingFaceTokenizer.newInstance(
                files.getCachedResource(repository + "tokenizer.json").getInputStream(),
                Map.of("padding", "true", "truncation", "true", "maxLength", "512"));
        this.session = environment.createSession(
                files.getCachedResource(repository + "onnx/model.onnx").getContentAsByteArray());
    }

    /** The best candidates, with the best one first. */
    public List<Document> rerank(String question, List<Document> candidates, int topN) {
        float[] scores = score(question, candidates);
        return IntStream.range(0, candidates.size())
                .mapToObj(i -> candidates.get(i).mutate().score((double) scores[i]).build())
                .sorted(Comparator.comparing(Document::getScore).reversed())
                .limit(topN)
                .toList();
    }

    private float[] score(String question, List<Document> candidates) {
        PairList<String, String> pairs = new PairList<>();
        candidates.forEach(candidate -> pairs.add(question, candidate.getText()));
        Encoding[] encodings = tokenizer.batchEncode(pairs);

        try (OnnxTensor ids = tensor(encodings, Encoding::getIds);
                OnnxTensor mask = tensor(encodings, Encoding::getAttentionMask);
                OnnxTensor types = tensor(encodings, Encoding::getTypeIds);
                OrtSession.Result result = session.run(
                        Map.of("input_ids", ids, "attention_mask", mask, "token_type_ids", types))) {
            float[][] output = (float[][]) result.get(0).getValue();    // one row with one number per pair
            float[] scores = new float[output.length];
            for (int i = 0; i < scores.length; i++) {
                scores[i] = output[i][0];
            }
            return scores;
        } catch (OrtException e) {
            throw new IllegalStateException("The reranker failed", e);
        }
    }

    private OnnxTensor tensor(Encoding[] encodings, Function<Encoding, long[]> numbers) throws OrtException {
        return OnnxTensor.createTensor(environment, Stream.of(encodings).map(numbers).toArray(long[][]::new));
    }
}
