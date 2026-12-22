package wonderland.evaluation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import com.openai.core.JsonField;
import com.openai.core.http.Headers;
import com.openai.errors.RateLimitException;
import com.openai.models.ErrorObject;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.document.Document;

import wonderland.FakeChatModel;
import wonderland.TestSettings;
import wonderland.evaluation.EvaluationProperties.Question;

class ExperimentRunnerTest {

    static final List<Question> QUESTIONS = List.of(new Question("one?", "1"), new Question("two?", "2"));

    @TempDir
    Path folder;

    String brokenFor = "";
    RuntimeException failure;

    /** Answers questions, and as the judge supports every claim, until it is told to fail. */
    FakeChatModel model = new FakeChatModel(prompt -> {
        boolean judge = prompt.getOptions().getModel().equals("judge-model");
        if (judge && !brokenFor.isEmpty() && prompt.getContents().contains(brokenFor)) {
            throw failure;
        }
        return judge
                ? """
                  {"notKnown": "", "claims": [{"claim": "c", "reason": "r", "supported": true}]}"""
                : "Answer to " + prompt.getContents().replaceAll("(?s).*Query: (\\S+).*", "$1");
    });

    private void run() throws Exception {
        EvaluationProperties lab = TestSettings.lab(folder, List.of("faithfulness"), QUESTIONS);
        Judge judge = new Judge(ChatClient.builder(model), lab);
        Metrics metrics = new Metrics(judge, mock(SemanticSimilarity.class));
        new ExperimentRunner(ChatClient.builder(model), model, metrics, judge, new ResultFiles(lab),
                TestSettings.product(folder, 2000, false), lab)
                .run("baseline", List.of(new Experiment(
                        Map.of("chunk_size", 60), query -> List.of(new Document("a chunk")))));
    }

    private List<String> files() throws Exception {
        try (Stream<Path> files = Files.list(folder.resolve("results"))) {
            return files.map(file -> file.getFileName().toString().replaceAll("_\\d{4}-.*\\.csv", ""))
                    .sorted().toList();
        }
    }

    private String file(String prefix) throws Exception {
        try (Stream<Path> files = Files.list(folder.resolve("results"))) {
            return Files.readString(files.filter(file -> file.getFileName().toString().startsWith(prefix))
                    .findFirst().orElseThrow());
        }
    }

    @Test
    void writesOneRowPerQuestionAndOneLinePerConfiguration() throws Exception {
        run();

        assertThat(files()).containsExactly("baseline_detailed", "baseline_summary");
        assertThat(file("baseline_detailed")).contains("Answer to one?", "Answer to two?", "a chunk");
        assertThat(file("baseline_summary")).isEqualTo("""
                chunk_size,questions,faithfulness,mean
                60,2,1.0,1.0
                """);
    }

    @Test
    void aRateLimitKeepsTheFinishedQuestionsForTheNextRun() throws Exception {
        int promptsBefore = runIntoTheRateLimit();
        run();

        assertThat(files()).containsExactly("baseline_detailed", "baseline_summary");
        assertThat(model.prompts.subList(promptsBefore, model.prompts.size()))
                .hasSize(2)    // one answer and one verdict, both for the second question
                .allSatisfy(prompt -> assertThat(prompt.getContents()).contains("two?"));
        assertThat(file("baseline_detailed")).contains("Answer to one?", "Answer to two?");
    }

    @Test
    void finishedQuestionsAreAskedAgainIfASettingOfTheModelHasChanged() throws Exception {
        int promptsBefore = runIntoTheRateLimit();
        model.temperature = 0.9;
        run();

        assertThat(model.prompts.subList(promptsBefore, model.prompts.size()))
                .hasSize(4)    // one answer and one verdict for each of the two questions
                .anySatisfy(prompt -> assertThat(prompt.getContents()).contains("one?"));
    }

    /** Scores the first question and stops at the second one. Returns the number of prompts so far. */
    private int runIntoTheRateLimit() throws Exception {
        brokenFor = "Answer to two?";
        failure = RateLimitException.builder()
                .headers(Headers.builder().build())
                .error(JsonField.of(ErrorObject.builder()
                        .message("tokens per day").code("rate_limit_exceeded").param("").type("tokens").build()))
                .build();
        run();
        assertThat(files()).containsExactly("baseline_checkpoint.jsonl");

        brokenFor = "";
        return model.prompts.size();
    }

    @Test
    void aBrokenVerdictCostsOneScoreAndNotTheRun() throws Exception {
        brokenFor = "Answer to two?";
        failure = new IllegalStateException("not the right form");
        run();

        assertThat(file("baseline_summary")).endsWith("60,2,1.0,1.0\n");    // the average of the one good score
        assertThat(file("baseline_detailed")).contains("NaN");
    }

    @Test
    void aCheckpointKeepsNaNAndTheTypesOfTheParameters() throws Exception {
        Path file = folder.resolve("checkpoint.jsonl");
        ScoredSample row = new ScoredSample(Map.of("chunk_size", 384, "use_hyde", true),
                new Sample("q", "a", List.of("c1", "c2"), "r"), Map.of("faithfulness", Double.NaN));
        new Checkpoint(file).save("key", row);

        assertThat(new Checkpoint(file).find("key")).isEqualTo(row);
        assertThat(new Checkpoint(file).find("another key")).isNull();
    }
}
