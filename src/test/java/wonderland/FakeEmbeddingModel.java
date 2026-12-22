package wonderland;

import java.util.List;
import java.util.stream.IntStream;

import org.springframework.ai.document.Document;
import org.springframework.ai.embedding.Embedding;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.embedding.EmbeddingRequest;
import org.springframework.ai.embedding.EmbeddingResponse;

/** Counts words: texts that share words get similar vectors. */
public class FakeEmbeddingModel implements EmbeddingModel {

    public int embeddedDocuments;

    @Override
    public float[] embed(String text) {
        float[] vector = new float[256];
        for (String word : text.toLowerCase().split("\\W+")) {
            vector[Math.floorMod(word.hashCode(), vector.length)]++;
        }
        return vector;
    }

    @Override
    public float[] embed(Document document) {
        embeddedDocuments++;
        return embed(document.getText());
    }

    @Override
    public EmbeddingResponse call(EmbeddingRequest request) {
        List<String> texts = request.getInstructions();
        return new EmbeddingResponse(IntStream.range(0, texts.size())
                .mapToObj(i -> new Embedding(embed(texts.get(i)), i))
                .toList());
    }
}
