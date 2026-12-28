package com.gabriele.spotifyai.infrastructure.adapter.ai;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.gabriele.spotifyai.application.port.out.PreferenceMemoryRerankerPort;
import com.gabriele.spotifyai.application.preference.RerankCandidate;
import com.gabriele.spotifyai.application.preference.RerankedMemory;
import com.gabriele.spotifyai.infrastructure.config.properties.PreferenceProperties;
import com.gabriele.spotifyai.shared.exception.PreferenceRerankException;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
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
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Scores query-memory pairs with a local cross-encoder served by llama.cpp.
 *
 * <p>The server is {@code llama-server --reranking} and the route is {@code POST /v1/rerank}.
 * Ollama's embedding route is a different model and is not used here. The score is the
 * server's relevance value, kept as a raw number. It is not a probability. Preference
 * text and the response body are not logged. Nothing is written to the database.
 *
 * <p>The bean exists only when reranking is explicitly enabled. The default production
 * strategy {@code embedding-only-v1} does not require it.
 */
@Slf4j
@Component
@Profile("!test")
@ConditionalOnProperty(prefix = "app.preferences.rerank", name = "enabled", havingValue = "true")
public class LocalCrossEncoderRerankerAdapter implements PreferenceMemoryRerankerPort {

    static final String DEFAULT_MODEL = "bge-reranker-v2-m3";

    private final RestClient restClient;
    private final ObjectMapper objectMapper;
    private final String model;
    private final int batchSize;
    private final int maxAttempts;

    @Autowired
    public LocalCrossEncoderRerankerAdapter(PreferenceProperties preferences) {
        PreferenceProperties.Rerank rerank = preferences.getRerank();
        this.restClient = client(rerank.getBaseUrl(), rerank.getTimeout());
        this.objectMapper = mapper();
        this.model = rerank.getModel();
        this.batchSize = rerank.getBatchSize();
        this.maxAttempts = rerank.getMaxAttempts() < 1 ? 2 : rerank.getMaxAttempts();
    }

    LocalCrossEncoderRerankerAdapter(RestClient restClient, String model, int batchSize) {
        this(restClient, model, batchSize, 1);
    }

    LocalCrossEncoderRerankerAdapter(RestClient restClient, String model, int batchSize, int maxAttempts) {
        this.restClient = restClient;
        this.objectMapper = mapper();
        this.model = model;
        this.batchSize = batchSize;
        this.maxAttempts = maxAttempts;
    }

    @Override
    @CircuitBreaker(name = "preference-rerank", fallbackMethod = "rerankFallback")
    public List<RerankedMemory> rerank(String query, List<RerankCandidate> candidates) {
        if (query == null || query.isBlank()) {
            throw PreferenceRerankException.permanent("INVALID_INPUT", "Rerank query must not be blank");
        }
        if (model == null || model.isBlank()) {
            throw PreferenceRerankException.permanent("INVALID_INPUT", "Cross-encoder model is not configured");
        }
        if (batchSize < 1) {
            throw PreferenceRerankException.permanent("INVALID_INPUT", "Cross-encoder batch size must be positive");
        }
        if (candidates == null || candidates.isEmpty()) {
            return List.of();
        }
        log.info("Reranking preference candidates: model={} count={} batchSize={}",
                model, candidates.size(), batchSize);
        return BoundedTransientRetry.call(
                maxAttempts,
                Duration.ofMillis(200),
                () -> rerankOnce(query, candidates),
                ex -> ex instanceof PreferenceRerankException pre && !pre.isPermanent());
    }

    private List<RerankedMemory> rerankFallback(
            String query, List<RerankCandidate> candidates, Throwable failure) {
        if (failure instanceof PreferenceRerankException rerank) {
            throw rerank;
        }
        if (failure instanceof CallNotPermittedException) {
            throw PreferenceRerankException.transientFailure(
                    "PROVIDER_UNAVAILABLE", "The local cross-encoder circuit breaker is open");
        }
        throw PreferenceRerankException.transientFailure(
                "PROVIDER_UNAVAILABLE", "The local cross-encoder call failed");
    }

    private List<RerankedMemory> rerankOnce(String query, List<RerankCandidate> candidates) {
        List<RerankedMemory> scored = new ArrayList<>();
        for (int start = 0; start < candidates.size(); start += batchSize) {
            int end = Math.min(start + batchSize, candidates.size());
            scored.addAll(scoreBatch(query, candidates.subList(start, end)));
        }
        return List.copyOf(scored);
    }

    private List<RerankedMemory> scoreBatch(String query, List<RerankCandidate> batch) {
        try {
            String body = objectMapper.writeValueAsString(requestBody(query, batch));
            String response = restClient.post()
                    .uri("/v1/rerank")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .body(String.class);
            double[] scores = readScores(response, batch.size());
            List<RerankedMemory> scored = new ArrayList<>();
            for (int i = 0; i < batch.size(); i++) {
                RerankCandidate candidate = batch.get(i);
                scored.add(new RerankedMemory(candidate.memoryId(), scores[i], candidate.originalRank()));
            }
            return scored;
        } catch (PreferenceRerankException ex) {
            throw ex;
        } catch (RuntimeException ex) {
            throw translate(ex);
        } catch (java.io.IOException ex) {
            throw PreferenceRerankException.permanent(
                    "INVALID_RESPONSE", "Cross-encoder returned a response that could not be read");
        }
    }

    private Map<String, Object> requestBody(String query, List<RerankCandidate> batch) {
        List<String> documents = new ArrayList<>();
        for (RerankCandidate candidate : batch) {
            if (candidate.content() == null || candidate.content().isBlank()) {
                throw PreferenceRerankException.permanent(
                        "INVALID_INPUT", "A rerank candidate has no preference text");
            }
            documents.add(candidate.content());
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", model);
        body.put("query", query);
        body.put("documents", documents);
        body.put("top_n", documents.size());
        return body;
    }

    private double[] readScores(String response, int expected) throws java.io.IOException {
        if (response == null || response.isBlank()) {
            throw PreferenceRerankException.permanent(
                    "INVALID_RESPONSE", "Cross-encoder returned an empty response");
        }
        JsonNode root = objectMapper.readTree(response);
        JsonNode results = root.get("results");
        if (results == null || !results.isArray() || results.size() != expected) {
            throw PreferenceRerankException.permanent(
                    "INVALID_RESPONSE", "Cross-encoder did not score every candidate");
        }
        double[] scores = new double[expected];
        boolean[] seen = new boolean[expected];
        for (JsonNode result : results) {
            JsonNode indexNode = result.get("index");
            if (indexNode == null || !indexNode.canConvertToInt()) {
                throw PreferenceRerankException.permanent(
                        "INVALID_RESPONSE", "Cross-encoder omitted a candidate index");
            }
            int index = indexNode.asInt();
            if (index < 0 || index >= expected || seen[index]) {
                throw PreferenceRerankException.permanent(
                        "INVALID_RESPONSE", "Cross-encoder returned a candidate index that does not match the batch");
            }
            JsonNode scoreNode = result.get("relevance_score");
            if (scoreNode == null || scoreNode.isNull()) {
                scoreNode = result.get("score");
            }
            if (scoreNode == null || !scoreNode.isNumber()) {
                throw PreferenceRerankException.permanent(
                        "INVALID_RESPONSE", "Cross-encoder returned a candidate without a score");
            }
            double score = scoreNode.asDouble();
            if (!Double.isFinite(score)) {
                throw PreferenceRerankException.permanent(
                        "INVALID_RESPONSE", "Cross-encoder returned a non-finite score");
            }
            scores[index] = score;
            seen[index] = true;
        }
        return scores;
    }

    private static PreferenceRerankException translate(RuntimeException failure) {
        if (failure instanceof CallNotPermittedException) {
            return PreferenceRerankException.transientFailure(
                    "PROVIDER_UNAVAILABLE", "The local cross-encoder circuit breaker is open");
        }
        RestClientResponseException http = find(failure, RestClientResponseException.class);
        if (http != null) {
            int status = http.getStatusCode().value();
            if (status == 404) {
                return PreferenceRerankException.permanent(
                        "MODEL_UNAVAILABLE", "The local cross-encoder does not expose reranking");
            }
            if (status >= 500) {
                return PreferenceRerankException.transientFailure(
                        "PROVIDER_UNAVAILABLE", "The local cross-encoder is unavailable");
            }
            return PreferenceRerankException.permanent(
                    "INVALID_RESPONSE", "The local cross-encoder rejected the rerank request");
        }
        if (find(failure, SocketTimeoutException.class) != null) {
            return PreferenceRerankException.transientFailure(
                    "TIMEOUT", "The local cross-encoder did not respond in time");
        }
        if (find(failure, ConnectException.class) != null || find(failure, ResourceAccessException.class) != null) {
            return PreferenceRerankException.transientFailure(
                    "PROVIDER_UNAVAILABLE", "The local cross-encoder is not reachable");
        }
        return PreferenceRerankException.permanent(
                "INVALID_RESPONSE", "The local cross-encoder returned a response that could not be read");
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
                ? Duration.ofSeconds(60)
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
