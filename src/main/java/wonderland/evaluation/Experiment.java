package wonderland.evaluation;

import java.util.Map;
import java.util.TreeMap;

import org.springframework.ai.rag.retrieval.search.DocumentRetriever;

/** One system to test: how it retrieves, and the parameters that describe it in the result files. */
public record Experiment(Map<String, Object> parameters, DocumentRetriever retriever) {

    public Experiment {
        parameters = new TreeMap<>(parameters);    // a fixed order for the columns
    }
}
