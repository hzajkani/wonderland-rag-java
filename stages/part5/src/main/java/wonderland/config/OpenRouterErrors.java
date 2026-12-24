package wonderland.config;

import java.io.IOException;
import java.util.Map;

import okhttp3.MediaType;
import okhttp3.Response;
import okhttp3.ResponseBody;
import org.springframework.ai.openai.http.okhttp.OpenAiHttpClientBuilderCustomizer;
import org.springframework.ai.openai.http.okhttp.SpringAiOpenAiHttpClient;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * OpenRouter sends the status 200 before the model has written a word. If the model fails after that, only the
 * text of the answer says so. This class gives such an answer the status of its error. Then it is a failure like
 * any other: tried again if that can help, and reported with the real reason.
 */
@Component
public class OpenRouterErrors implements OpenAiHttpClientBuilderCustomizer {

    private final JsonMapper jsonMapper = new JsonMapper();

    @Override
    public void customize(SpringAiOpenAiHttpClient.Builder httpClient) {
        httpClient.interceptor(chain -> withTheRealStatus(chain.proceed(chain.request())));
    }

    private Response withTheRealStatus(Response response) throws IOException {
        MediaType type = response.body().contentType();
        if (!response.isSuccessful() || type == null || !type.subtype().equals("json")) {
            return response;
        }

        // The body can be read only once, so every answer gets a new one
        String text = response.body().string();
        JsonNode answer = jsonMapper.readTree(text);
        JsonNode error = answer.path("error").isObject() ? answer.path("error") : answer.at("/choices/0/error");
        if (!error.isObject()) {
            return response.newBuilder().body(ResponseBody.create(text, type)).build();
        }
        return response.newBuilder()
                .code(error.path("code").asInt(502))
                .body(ResponseBody.create(jsonMapper.writeValueAsString(Map.of("error", error)), type))
                .build();
    }
}
