package com.gabriele.spotifyai.infrastructure.adapter.ai;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.gabriele.spotifyai.application.port.out.PreferenceEmbeddingPort;
import com.gabriele.spotifyai.application.preference.EmbeddingVector;
import com.gabriele.spotifyai.infrastructure.config.properties.PreferenceProperties;
import com.gabriele.spotifyai.shared.exception.PreferenceEmbeddingException;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.context.annotation.Profile;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import java.net.ConnectException;
import java.net.SocketTimeoutException;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Local embedding adapter for Ollama's {@code POST /api/embed} endpoint.
 *
 * <p>Spring AI 1.0.0-M4 in this project is the OpenAI starter. Its Ollama client is not
 * on the classpath, and that generation of the client called the older embeddings route.
 * This adapter uses the same {@code RestClient} style as the other HTTP adapters.
 * The stored model id is the configured name, so indexing and search stay on one id
 * even when Ollama echoes a tag such as {@code bge-m3:latest}. Preference text and the
 * response body are not logged.
 */
@Slf4j
@Component
@Profile("!test")
@ConditionalOnExpression("${app.preferences.embedding.enabled:false} and '${app.preferences.embedding.provider:openai}' == 'ollama'")
public class OllamaPreferenceEmbeddingAdapter implements PreferenceEmbeddingPort {

    static final String DEFAULT_MODEL = "bge-m3";
    static final int BGE_M3_DIMENSIONS = 1024;

    private final RestClient restClient;
    private final ObjectMapper objectMapper;
    private final String model;
    private final int expectedDimensions;
    private final int maxAttempts;

    @Autowired
    public OllamaPreferenceEmbeddingAdapter(PreferenceProperties preferences) {
        PreferenceProperties.Embedding embedding = preferences.getEmbedding();
        this.restClient = client(embedding.getBaseUrl(), embedding.getTimeout());
        this.objectMapper = mapper();
        this.model = embedding.getModel();
        this.expectedDimensions = embedding.getDimensions();
        this.maxAttempts = embedding.getMaxAttempts() < 1 ? 2 : embedding.getMaxAttempts();
    }

    OllamaPreferenceEmbeddingAdapter(RestClient restClient, String model, int expectedDimensions) {
        this(restClient, model, expectedDimensions, 1);
    }

    OllamaPreferenceEmbeddingAdapter(RestClient restClient, String model, int expectedDimensions, int maxAttempts) {
        this.restClient = restClient;
        this.objectMapper = mapper();
        this.model = model;
        this.expectedDimensions = expectedDimensions;
        this.maxAttempts = maxAttempts;
    }

    @Override
    @CircuitBreaker(name = "preference-embedding", fallbackMethod = "embedFallback")
    public EmbeddingVector embed(String text) {
        if (text == null || text.isBlank()) {
            throw PreferenceEmbeddingException.permanent("INVALID_INPUT", "Preference text must not be blank");
        }
        if (model == null || model.isBlank()) {
            throw PreferenceEmbeddingException.permanent("INVALID_INPUT", "Ollama embedding model is not configured");
        }
        log.info("Embedding preference text with Ollama: model={} textLength={}", model, text.length());
        return BoundedTransientRetry.call(
                maxAttempts,
                Duration.ofMillis(200),
                () -> embedOnce(text),
                ex -> ex instanceof PreferenceEmbeddingException pee && !pee.isPermanent());
    }

    private EmbeddingVector embedFallback(String text, Throwable failure) {
        if (failure instanceof PreferenceEmbeddingException embedding) {
            throw embedding;
        }
        if (failure instanceof CallNotPermittedException) {
            throw PreferenceEmbeddingException.transientFailure(
                    "PROVIDER_UNAVAILABLE", "Ollama circuit breaker is open");
        }
        throw PreferenceEmbeddingException.transientFailure(
                "PROVIDER_UNAVAILABLE", "Ollama embedding call failed");
    }

    private EmbeddingVector embedOnce(String text) {
        try {
            String body = objectMapper.writeValueAsString(requestBody(text));
            String response = restClient.post()
                    .uri("/api/embed")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .body(String.class);
            float[] values = readEmbedding(response);
            EmbeddingVector vector = EmbeddingVector.of(model, values, expectedDimensions);
            log.info("Ollama embedding accepted: {}", vector);
            return vector;
        } catch (PreferenceEmbeddingException ex) {
            throw ex;
        } catch (RuntimeException ex) {
            throw translate(ex);
        } catch (java.io.IOException ex) {
            throw PreferenceEmbeddingException.permanent(
                    "INVALID_RESPONSE", "Ollama returned a response that could not be read");
        }
    }

    private Map<String, Object> requestBody(String text) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", model);
        body.put("input", text);
        return body;
    }

    private float[] readEmbedding(String response) throws java.io.IOException {
        if (response == null || response.isBlank()) {
            throw PreferenceEmbeddingException.permanent(
                    "INVALID_RESPONSE", "Ollama returned an empty response");
        }
        JsonNode root = objectMapper.readTree(response);
        JsonNode echoed = root.get("model");
        if (echoed != null && !echoed.isNull() && !sameModel(model, echoed.asText(""))) {
            throw PreferenceEmbeddingException.permanent(
                    "INVALID_RESPONSE", "Ollama returned a different model than the one requested");
        }
        JsonNode embeddings = root.get("embeddings");
        if (embeddings == null || !embeddings.isArray() || embeddings.size() != 1 || !embeddings.get(0).isArray()) {
            throw PreferenceEmbeddingException.permanent(
                    "INVALID_RESPONSE", "Ollama returned no embedding");
        }
        JsonNode row = embeddings.get(0);
        float[] values = new float[row.size()];
        for (int i = 0; i < row.size(); i++) {
            JsonNode value = row.get(i);
            if (value == null || !value.isNumber()) {
                throw PreferenceEmbeddingException.permanent(
                        "INVALID_RESPONSE", "Ollama returned a non-numeric embedding value");
            }
            values[i] = value.floatValue();
        }
        return values;
    }

    static boolean sameModel(String configured, String returned) {
        if (returned == null || returned.isBlank()) {
            return false;
        }
        return configured.equals(returned)
                || returned.startsWith(configured + ":")
                || configured.startsWith(returned + ":");
    }

    private static PreferenceEmbeddingException translate(RuntimeException failure) {
        if (failure instanceof CallNotPermittedException) {
            return PreferenceEmbeddingException.transientFailure(
                    "PROVIDER_UNAVAILABLE", "Ollama circuit breaker is open");
        }
        RestClientResponseException http = find(failure, RestClientResponseException.class);
        if (http != null) {
            int status = http.getStatusCode().value();
            if (status == 404) {
                return PreferenceEmbeddingException.permanent(
                        "MODEL_UNAVAILABLE", "Ollama does not have the configured embedding model");
            }
            if (status >= 500) {
                return PreferenceEmbeddingException.transientFailure(
                        "PROVIDER_UNAVAILABLE", "Ollama is unavailable");
            }
            return PreferenceEmbeddingException.permanent(
                    "INVALID_RESPONSE", "Ollama rejected the embedding request");
        }
        if (find(failure, SocketTimeoutException.class) != null) {
            return PreferenceEmbeddingException.transientFailure(
                    "TIMEOUT", "Ollama did not respond in time");
        }
        if (find(failure, ConnectException.class) != null || find(failure, ResourceAccessException.class) != null) {
            return PreferenceEmbeddingException.transientFailure(
                    "PROVIDER_UNAVAILABLE", "Ollama is not reachable");
        }
        return PreferenceEmbeddingException.permanent(
                "INVALID_RESPONSE", "Ollama returned a response that could not be read");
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

    static RestClient client(String baseUrl, Duration timeout) {
        Duration bounded = timeout == null || timeout.isZero() || timeout.isNegative()
                ? Duration.ofSeconds(30)
                : timeout;
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(bounded);
        factory.setReadTimeout(bounded);
        String root = baseUrl == null ? "" : baseUrl.trim();
        if (root.endsWith("/")) {
            root = root.substring(0, root.length() - 1);
        }
        return RestClient.builder().baseUrl(root).requestFactory(factory).build();
    }

    private static ObjectMapper mapper() {
        return JsonMapper.builder()
                .enable(com.fasterxml.jackson.core.json.JsonReadFeature.ALLOW_NON_NUMERIC_NUMBERS)
                .build();
    }
}
