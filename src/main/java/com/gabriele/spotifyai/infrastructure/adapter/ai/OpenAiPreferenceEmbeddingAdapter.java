package com.gabriele.spotifyai.infrastructure.adapter.ai;

import com.gabriele.spotifyai.application.port.out.PreferenceEmbeddingPort;
import com.gabriele.spotifyai.application.preference.EmbeddingVector;
import com.gabriele.spotifyai.infrastructure.config.properties.PreferenceProperties;
import com.gabriele.spotifyai.shared.exception.PreferenceEmbeddingException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.embedding.EmbeddingRequest;
import org.springframework.ai.embedding.EmbeddingResponse;
import org.springframework.ai.openai.OpenAiEmbeddingOptions;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatusCode;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClientResponseException;

import java.util.List;

/**
 * OpenAI embedding adapter. Chat stays on Groq; this bean exists only when preference
 * indexing or retrieval has turned the embedding client on. It uses the embedding
 * API key configured on {@code spring.ai.openai.embedding}. The indexing worker
 * stays off unless its own flag is set.
 *
 * <p>Spring AI's {@code embed(String)} builds a request with empty options and then
 * merges them with the model's defaults. This adapter sends the model and the dimension
 * on the request itself, so a blank merge cannot drop {@code text-embedding-3-small}
 * or {@code 1536}. The returned length is checked again before the vector is accepted.
 */
@Slf4j
@Component
@Profile("!test")
@ConditionalOnExpression("${app.preferences.embedding.enabled:false} and '${app.preferences.embedding.provider:openai}' == 'openai'")
public class OpenAiPreferenceEmbeddingAdapter implements PreferenceEmbeddingPort {

    private final EmbeddingModel embeddingModel;
    private final PreferenceProperties preferences;

    public OpenAiPreferenceEmbeddingAdapter(EmbeddingModel embeddingModel, PreferenceProperties preferences) {
        this.embeddingModel = embeddingModel;
        this.preferences = preferences;
    }

    @Override
    public EmbeddingVector embed(String text) {
        if (text == null || text.isBlank()) {
            throw PreferenceEmbeddingException.permanent("INVALID_INPUT", "Preference text must not be blank");
        }
        String model = preferences.getEmbedding().getModel();
        int dimensions = preferences.getEmbedding().getDimensions();
        log.info("Embedding preference text: model={} textLength={}", model, text.length());

        OpenAiEmbeddingOptions options = OpenAiEmbeddingOptions.builder()
                .withModel(model)
                .withDimensions(dimensions)
                .build();
        try {
            EmbeddingResponse response = embeddingModel.call(new EmbeddingRequest(List.of(text), options));
            float[] values = readSingleVector(response);
            EmbeddingVector vector = EmbeddingVector.of(model, values, dimensions);
            log.info("Embedding accepted: {}", vector);
            return vector;
        } catch (PreferenceEmbeddingException ex) {
            throw ex;
        } catch (RuntimeException ex) {
            throw translate(ex);
        }
    }

    private static float[] readSingleVector(EmbeddingResponse response) {
        if (response == null || response.getResults() == null || response.getResults().size() != 1
                || response.getResults().get(0) == null || response.getResults().get(0).getOutput() == null) {
            throw PreferenceEmbeddingException.permanent(
                    "INVALID_RESPONSE", "Embedding provider returned no vector");
        }
        return response.getResults().get(0).getOutput();
    }

    /**
     * Maps a provider failure to a stable code. The provider exception is not attached:
     * its message often contains the HTTP body, and that body must not reach logs.
     */
    private static PreferenceEmbeddingException translate(RuntimeException failure) {
        RestClientResponseException http = find(failure, RestClientResponseException.class);
        if (http != null) {
            HttpStatusCode status = http.getStatusCode();
            if (status.value() == 401 || status.value() == 403) {
                return PreferenceEmbeddingException.permanent(
                        "AUTHENTICATION", "Embedding provider rejected the API key");
            }
            if (status.value() == 429) {
                return PreferenceEmbeddingException.transientFailure(
                        "RATE_LIMIT", "Embedding provider rate limit");
            }
            if (status.is5xxServerError()) {
                return PreferenceEmbeddingException.transientFailure(
                        "PROVIDER_UNAVAILABLE", "Embedding provider is unavailable");
            }
            return PreferenceEmbeddingException.permanent(
                    "INVALID_RESPONSE", "Embedding provider rejected the request");
        }
        if (find(failure, ResourceAccessException.class) != null) {
            return PreferenceEmbeddingException.transientFailure(
                    "TIMEOUT", "Embedding provider did not respond in time");
        }
        return PreferenceEmbeddingException.transientFailure(
                "PROVIDER_UNAVAILABLE", "Embedding provider call failed");
    }

    private static <T extends Throwable> T find(Throwable failure, Class<T> type) {
        Throwable current = failure;
        while (current != null) {
            if (type.isInstance(current)) {
                return type.cast(current);
            }
            current = current.getCause();
        }
        return null;
    }
}
