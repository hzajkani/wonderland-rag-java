package wonderland.evaluation;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonPropertyOrder;
import org.springframework.stereotype.Component;

/**
 * The four metrics. The judge only makes small yes-or-no decisions; the score is calculated here.
 * A score is NaN when there is nothing to measure, for example the claims of "I don't know".
 */
@Component
public class Metrics {

    private final Judge judge;
    private final SemanticSimilarity similarity;

    public Metrics(Judge judge, SemanticSimilarity similarity) {
        this.judge = judge;
        this.similarity = similarity;
    }

    public double score(String metric, Sample sample) {
        return switch (metric) {
            case "faithfulness" -> supportedShare(sample.response(), sample);
            case "answer_correctness" -> answerCorrectness(sample);
            case "context_precision" -> contextPrecision(sample);
            case "context_recall" -> supportedShare(sample.reference(), sample);
            default -> throw new IllegalArgumentException("Unknown metric: " + metric);
        };
    }

    // --- Faithfulness and Context Recall: which share of an answer do the chunks support? ---

    /** The judge fills in the fields in this order. Without the annotation, Spring AI sorts them by name. */
    @JsonPropertyOrder({"notKnown", "claims"})
    record Claims(String notKnown, List<Claim> claims) {
    }

    record Claim(String claim, String reason, boolean supported) {
    }

    private double supportedShare(String answer, Sample sample) {
        Claims verdict = judge.fillIn(Claims.class, """
                Check which claims of an answer are backed up by the sources.
                1. If the answer itself says that something is not known, like "I don't know", copy these words
                   to notKnown and list no claims. Otherwise leave notKnown empty.
                2. Split the answer into claims, no matter whether they are true. Each claim states one single
                   fact in a full sentence. Complete a short answer like "In Paris" with the words of the question.
                3. Decide for every claim whether it follows from the sources alone, without any
                   knowledge of your own. Give the reason in a few words first.

                <question>
                %s
                </question>

                <answer>
                %s
                </answer>

                <sources>
                %s
                </sources>""".formatted(sample.question(), answer, numbered(sample.contexts())));
        if (!verdict.notKnown().isBlank()) {
            return Double.NaN;
        }
        return verdict.claims().stream().mapToInt(claim -> claim.supported() ? 1 : 0).average()
                .orElseThrow(() -> new IllegalStateException("the judge found no claims in the answer"));
    }

    // --- Context Precision: are the useful chunks at the top of the list? ---

    record Chunks(List<Chunk> chunks) {
    }

    /** The number is a short, because Groq refuses the schema that Spring AI writes for an int. */
    record Chunk(short number, String reason, boolean useful) {
    }

    private double contextPrecision(Sample sample) {
        List<Chunk> chunks = judge.fillIn(Chunks.class, """
                A search returned the sources below for a question. Rate every source once, in the given order.
                A source is useful if it confirms at least one fact of the correct answer, even if the rest is
                missing. Give the reason in a few words first.

                <question>
                %s
                </question>

                <correct_answer>
                %s
                </correct_answer>

                <sources>
                %s
                </sources>""".formatted(sample.question(), sample.reference(), numbered(sample.contexts()))).chunks();
        if (chunks.size() != sample.contexts().size()) {
            throw new IllegalStateException("The judge rated " + chunks.size() + " chunks instead of "
                    + sample.contexts().size());
        }
        return averagePrecision(chunks.stream().map(Chunk::useful).toList());
    }

    /** For every useful chunk: the share of useful chunks down to its rank. Then the average. */
    static double averagePrecision(List<Boolean> useful) {
        double sum = 0;
        int found = 0;
        for (int rank = 1; rank <= useful.size(); rank++) {
            if (useful.get(rank - 1)) {
                found++;
                sum += (double) found / rank;
            }
        }
        return found == 0 ? 0 : sum / found;
    }

    // --- Answer Correctness: three quarters shared facts, one quarter similar wording ---

    record Comparison(List<String> inBoth, List<String> onlyInAnswer, List<String> onlyInReference) {
    }

    private double answerCorrectness(Sample sample) {
        Comparison facts = judge.fillIn(Comparison.class, """
                Compare an answer with the reference answer to the same question. Split both into short
                claims that state one fact each, and sort every claim into one of three lists:
                - inBoth: claims of the answer that the reference confirms
                - onlyInAnswer: claims of the answer that the reference does not confirm
                - onlyInReference: claims of the reference that are missing in the answer
                Read an answer like "I don't know" as the claim "The story does not say it". The reference confirms
                this claim if it also says that the story gives no such information or reason.

                <question>
                %s
                </question>

                <answer>
                %s
                </answer>

                <reference>
                %s
                </reference>""".formatted(sample.question(), sample.response(), sample.reference()));
        double factScore = f1(facts.inBoth().size(), facts.onlyInAnswer().size(), facts.onlyInReference().size());
        return 0.75 * factScore + 0.25 * similarity.between(sample.response(), sample.reference());
    }

    /** 1 if both texts state the same facts; extra and missing facts pull it down equally. */
    static double f1(int shared, int extra, int missing) {
        return shared == 0 ? 0 : shared / (shared + 0.5 * (extra + missing));
    }

    private static String numbered(List<String> contexts) {
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < contexts.size(); i++) {
            text.append("<source number=\"%d\">\n%s\n</source>\n".formatted(i + 1, contexts.get(i)));
        }
        return text.toString();
    }
}
