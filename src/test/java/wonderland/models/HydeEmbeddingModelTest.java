package wonderland.models;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.springframework.ai.document.Document;

import wonderland.FakeChatModel;
import wonderland.FakeEmbeddingModel;
import wonderland.TestSettings;

class HydeEmbeddingModelTest {

    FakeChatModel model = new FakeChatModel(prompt -> "the Dormouse sleeps");
    FakeEmbeddingModel plain = new FakeEmbeddingModel();
    HydeEmbeddingModel hyde = new HydeEmbeddingModel(
            plain, new HelperModel(model, TestSettings.product(Path.of("."), 2000, true)));

    @Test
    void aQuestionBecomesTheAverageOfThePassageAndTheQuestion() {
        float[] passage = plain.embed("the Dormouse sleeps");
        float[] question = plain.embed("sleepy mouse");
        float[] result = hyde.embed("sleepy mouse");

        for (int i = 0; i < result.length; i++) {
            assertThat(result[i]).isEqualTo((passage[i] + question[i]) / 2);
        }
    }

    @Test
    void chunksAndTheVectorSizeNeedNoLlmCall() {
        assertThat(hyde.embed(new Document("a chunk"))).isEqualTo(plain.embed("a chunk"));
        assertThat(hyde.dimensions()).isEqualTo(256);
        assertThat(model.prompts).isEmpty();
    }
}
