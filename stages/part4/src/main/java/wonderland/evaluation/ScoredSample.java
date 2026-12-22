package wonderland.evaluation;

import java.util.Map;

/** One row of the result file: the sample, its scores and the parameters of the experiment. */
public record ScoredSample(Map<String, Object> parameters, Sample sample, Map<String, Double> scores) {
}
