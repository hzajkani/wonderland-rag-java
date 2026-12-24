package wonderland.evaluation;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

import com.openai.errors.OpenAIServiceException;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.ChatClientResponse;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.document.Document;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.ai.rag.advisor.RetrievalAugmentationAdvisor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.stereotype.Component;

import wonderland.config.WonderlandProperties;
import wonderland.evaluation.EvaluationProperties.Question;

/** Asks every question to every system under test, lets the judge score the answers, saves the results. */
@Component
public class ExperimentRunner {

    private final ChatClient.Builder chatClientBuilder;
    private final String mainModel;
    private final Metrics metrics;
    private final Judge judge;
    private final ResultFiles resultFiles;
    private final WonderlandProperties product;
    private final EvaluationProperties lab;

    public ExperimentRunner(
            ChatClient.Builder chatClientBuilder,
            ChatModel chatModel,
            @Value("${spring.ai.openai.base-url}") String service,
            Metrics metrics,
            Judge judge,
            ResultFiles resultFiles,
            WonderlandProperties product,
            EvaluationProperties lab) {
        this.chatClientBuilder = chatClientBuilder;
        OpenAiChatOptions model = (OpenAiChatOptions) chatModel.getOptions();
        this.mainModel = Arrays.asList(service, model.getModel(), model.getTemperature(), model.getTopP(),
                model.getReasoningEffort(), model.getMaxCompletionTokens()).toString();
        this.metrics = metrics;
        this.judge = judge;
        this.resultFiles = resultFiles;
        this.product = product;
        this.lab = lab;
    }

    public void run(String stage, List<Experiment> experiments) throws Exception {
        Checkpoint checkpoint = new Checkpoint(lab.resultsPath().resolve(stage + "_checkpoint.jsonl"));
        List<ScoredSample> rows;
        try {
            rows = scoreAll(experiments, checkpoint);
        } catch (RuntimeException e) {
            if (!isTheServiceDown(e)) {
                throw e;
            }
            IO.println("\nStopped, because the LLM service does not answer: "
                    + NestedExceptionUtils.getMostSpecificCause(e).getMessage());
            IO.println("Every scored question is saved. Run the same command later to continue.");
            return;
        }
        resultFiles.save(stage, rows);
        checkpoint.delete();
        resultFiles.printSummary(stage);
    }

    private List<ScoredSample> scoreAll(List<Experiment> experiments, Checkpoint checkpoint)
            throws IOException, InterruptedException {
        List<Question> questions = lab.questions().stream().limit(lab.questionLimit()).toList();
        int jobs = experiments.size() * questions.size();
        List<ScoredSample> rows = new ArrayList<>();

        for (Experiment experiment : experiments) {
            ChatClient system = systemUnderTest(experiment);

            for (Question question : questions) {
                IO.println("[%d/%d] %s %s".formatted(
                        rows.size() + 1, jobs, experiment.parameters(), question.question()));
                String key = checkpointKey(experiment, question);
                ScoredSample row = checkpoint.find(key);

                if (row != null) {
                    IO.println("  Scored in an earlier run, skipping.");
                } else {
                    int callsBefore = judge.calls();
                    int tokensBefore = judge.tokens();

                    // The system under test answers, then the judge scores the answer
                    Sample sample = ask(system, question);
                    row = new ScoredSample(experiment.parameters(), sample, score(sample));
                    checkpoint.save(key, row);

                    IO.println("  %s | judge: %d calls, %d tokens".formatted(
                            asText(row.scores()), judge.calls() - callsBefore, judge.tokens() - tokensBefore));
                    if (rows.size() + 1 < jobs) {
                        Thread.sleep(lab.pause());
                    }
                }
                rows.add(row);
            }
        }
        return rows;
    }

    /** The product's prompt and model with the retriever of the experiment. No memory: every question on its own. */
    private ChatClient systemUnderTest(Experiment experiment) {
        return chatClientBuilder.clone()
                .defaultSystem(product.systemPrompt())
                .defaultAdvisors(RetrievalAugmentationAdvisor.builder()
                        .documentRetriever(experiment.retriever())
                        .build())
                .build();
    }

    @SuppressWarnings("unchecked")
    private static Sample ask(ChatClient system, Question question) {
        ChatClientResponse answer = system.prompt().user(question.question()).call().chatClientResponse();
        var chunks = (List<Document>) answer.context().get(RetrievalAugmentationAdvisor.DOCUMENT_CONTEXT);
        return new Sample(
                question.question(),
                answer.chatResponse().getResult().getOutput().getText(),
                chunks.stream().map(Document::getText).toList(),
                question.reference());
    }

    /** One broken answer of the judge costs one score, not the whole run. */
    private Map<String, Double> score(Sample sample) {
        Map<String, Double> scores = new LinkedHashMap<>();
        for (String metric : lab.metrics()) {
            try {
                scores.put(metric, metrics.score(metric, sample));
            } catch (RuntimeException e) {
                if (isTheServiceDown(e)) {
                    throw e;
                }
                IO.println("  " + metric + " failed: " + e.getMessage());
                scores.put(metric, Double.NaN);
            }
        }
        return scores;
    }

    /** No access, no credit, no such model, too many requests, no answer: the next question would fail as well. */
    private static boolean isTheServiceDown(RuntimeException e) {
        return switch (NestedExceptionUtils.getMostSpecificCause(e)) {
            case IOException _ -> true;
            case OpenAIServiceException refusal -> switch (refusal.statusCode()) {
                case 401, 402, 403, 404, 429 -> true;
                default -> refusal.statusCode() >= 500;
            };
            default -> false;
        };
    }

    /** Every setting that influences a score. If one of them changes, the question is scored again. */
    private String checkpointKey(Experiment experiment, Question question) {
        return String.join(" | ",
                question.toString(), experiment.parameters().toString(), mainModel, product.toString(),
                lab.judgeModel(), lab.judgeReasoningEffort(), lab.similarityModel(), lab.metrics().toString());
    }

    private static String asText(Map<String, Double> scores) {
        return scores.entrySet().stream()
                .map(score -> "%s=%s".formatted(score.getKey(), String.format(Locale.ROOT, "%.2f", score.getValue())))
                .collect(Collectors.joining(", "));
    }
}
