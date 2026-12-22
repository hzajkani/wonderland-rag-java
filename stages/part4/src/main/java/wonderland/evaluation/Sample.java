package wonderland.evaluation;

import java.util.List;

/** One answered test question: everything that the metrics compare with each other. */
public record Sample(String question, String response, List<String> contexts, String reference) {
}
