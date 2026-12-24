package wonderland.evaluation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.converter.BeanOutputConverter;

import wonderland.FakeChatModel;
import wonderland.TestSettings;

class MetricsTest {

    static final Sample SAMPLE = new Sample("question?", "the answer", List.of("chunk A", "chunk B"), "the reference");

    /** Scores the sample with a judge that always fills in the same form. */
    private double score(String metric, String form) {
        SemanticSimilarity similarity = mock(SemanticSimilarity.class);
        when(similarity.between(any(), any())).thenReturn(0.8);
        return new Metrics(judge(form), similarity).score(metric, SAMPLE);
    }

    private static Judge judge(String form) {
        return new Judge(ChatClient.builder(new FakeChatModel(prompt -> form)),
                TestSettings.lab(Path.of("."), List.of(), List.of()));
    }

    /** With the default temperature, the same prompt gets a different verdict much more often. */
    @Test
    void theJudgeHasTheTemperatureZero() {
        FakeChatModel model = new FakeChatModel(prompt -> "{\"notKnown\": \"I don't know\", \"claims\": []}");
        new Judge(ChatClient.builder(model), TestSettings.lab(Path.of("."), List.of(), List.of()))
                .fillIn(Metrics.Claims.class, "Which claims does the answer make?");
        assertThat(model.prompts.getFirst().getOptions().getTemperature()).isZero();
    }

    @Test
    void faithfulnessIsTheShareOfSupportedClaims() {
        String form = """
                {"notKnown": "", "claims": [
                  {"claim": "a", "reason": "in source 1", "supported": true},
                  {"claim": "b", "reason": "in source 2", "supported": true},
                  {"claim": "c", "reason": "not there", "supported": false}]}""";
        assertThat(score("faithfulness", form)).isCloseTo(2 / 3.0, within(1e-9));
        assertThat(score("context_recall", form)).isCloseTo(2 / 3.0, within(1e-9));
    }

    @Test
    void iDontKnowHasNoFaithfulness() {
        assertThat(score("faithfulness", "{\"notKnown\": \"I don't know\", \"claims\": []}")).isNaN();
    }

    @Test
    void aMissingListOfClaimsIsAnErrorAndNotAScore() {
        assertThatThrownBy(() -> score("faithfulness", "{\"notKnown\": \"\", \"claims\": []}"))
                .hasMessageContaining("no claims");
    }

    @Test
    void contextPrecisionDependsOnTheRank() {
        assertThat(Metrics.averagePrecision(List.of(true, false, false, false, false))).isEqualTo(1);
        assertThat(Metrics.averagePrecision(List.of(false, false, false, false, true))).isEqualTo(0.2);
        assertThat(Metrics.averagePrecision(List.of(true, false, true))).isCloseTo((1 + 2 / 3.0) / 2, within(1e-9));
        assertThat(Metrics.averagePrecision(List.of(false, false))).isZero();
        assertThat(score("context_precision", """
                {"chunks": [{"number": 1, "reason": "other scene", "useful": false},
                            {"number": 2, "reason": "right scene", "useful": true}]}""")).isEqualTo(0.5);
    }

    @Test
    void aMissingVerdictIsAnErrorAndNotAScore() {
        assertThatThrownBy(() -> score("context_precision",
                "{\"chunks\": [{\"number\": 1, \"reason\": \"r\", \"useful\": true}]}"))
                .hasMessageContaining("rated 1 chunks instead of 2");
    }

    @Test
    void answerCorrectnessCountsFactsAndWording() {
        // 1 shared, 1 extra, 1 missing: F1 = 0.5; and the similarity is 0.8
        assertThat(score("answer_correctness", """
                {"inBoth": ["a"], "onlyInAnswer": ["b"], "onlyInReference": ["c"]}"""))
                .isCloseTo(0.75 * 0.5 + 0.25 * 0.8, within(1e-9));
        assertThat(Metrics.f1(0, 3, 0)).isZero();
        assertThat(Metrics.f1(3, 0, 0)).isEqualTo(1);
    }

    @Test
    void theJudgeCountsItsCallsAndTokens() {
        Judge judge = judge("{\"notKnown\": \"I don't know\", \"claims\": []}");
        judge.fillIn(Metrics.Claims.class, "one");
        judge.fillIn(Metrics.Claims.class, "two");
        assertThat(judge.calls()).isEqualTo(2);
        assertThat(judge.tokens()).isEqualTo(240);
    }

    /** Groq refuses a schema with a "format" for a number, and Spring AI writes one for every int. */
    @ParameterizedTest
    @ValueSource(classes = {Metrics.Claims.class, Metrics.Chunks.class, Metrics.Comparison.class})
    void groqAcceptsTheForms(Class<?> form) {
        assertThat(new BeanOutputConverter<>(form).getJsonSchema()).doesNotContain("\"format\"");
    }
}
