package com.gabriele.spotifyai.infrastructure.config;

import com.gabriele.spotifyai.infrastructure.config.properties.PreferenceProperties;
import jakarta.annotation.PostConstruct;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * Stops the application when indexing or retrieval is turned on without a usable
 * embedding provider. OpenAI still needs its own key, separate from the Groq chat
 * key. Ollama does not. The indexing worker is not required for retrieval and is
 * not started here.
 */
@Component
@Profile("!test")
public class PreferenceIndexingConfigurationGuard {

    static final int REQUIRED_DIMENSIONS = 1536;
    static final String REQUIRED_MODEL = "text-embedding-3-small";

    private final PreferenceProperties preferences;
    private final String chatApiKey;
    private final String embeddingApiKey;

    public PreferenceIndexingConfigurationGuard(
            PreferenceProperties preferences,
            @Value("${spring.ai.openai.api-key:}") String chatApiKey,
            @Value("${spring.ai.openai.embedding.api-key:}") String embeddingApiKey) {
        this.preferences = preferences;
        this.chatApiKey = chatApiKey;
        this.embeddingApiKey = embeddingApiKey;
    }

    @PostConstruct
    void validate() {
        validateDistanceCutoff();
        validateRerank();
        validateRetrievalStrategy();
        boolean indexing = preferences.getIndexing().isEnabled();
        boolean retrieval = preferences.getRetrieval().isEnabled();
        if (!indexing && !retrieval) {
            return;
        }
        String provider = preferences.getEmbedding().getProvider();
        if (provider != null && provider.equalsIgnoreCase("ollama")) {
            validateOllama();
            return;
        }
        if (provider != null && !provider.isBlank() && !provider.equalsIgnoreCase("openai")) {
            throw new IllegalStateException("Embedding provider must be openai or ollama");
        }
        String feature = indexing ? "Preference indexing" : "Preference retrieval";
        if (embeddingApiKey == null || embeddingApiKey.isBlank()) {
            throw new IllegalStateException(
                    feature + " is enabled but OPENAI_EMBEDDING_API_KEY is empty");
        }
        if (embeddingApiKey.equals(chatApiKey)) {
            throw new IllegalStateException(
                    "OPENAI_EMBEDDING_API_KEY must be an OpenAI key, separate from the Groq chat key");
        }
        if (preferences.getEmbedding().getDimensions() != REQUIRED_DIMENSIONS) {
            throw new IllegalStateException(
                    "OpenAI embeddings must be " + REQUIRED_DIMENSIONS + " dimensions");
        }
        if (!REQUIRED_MODEL.equals(preferences.getEmbedding().getModel())) {
            throw new IllegalStateException("The configured embedding model must be " + REQUIRED_MODEL);
        }
    }

    private void validateDistanceCutoff() {
        PreferenceProperties.Retrieval retrieval = preferences.getRetrieval();
        Double cutoff = retrieval.parsedMaxCosineDistance();
        if (cutoff != null && (!Double.isFinite(cutoff) || cutoff < 0d || cutoff > 2d)) {
            throw new IllegalStateException(
                    "app.preferences.retrieval.max-cosine-distance must be between 0 and 2");
        }
        Double abstentionDistance = retrieval.parsedMaxDistanceForAbstention();
        if (abstentionDistance != null
                && (!Double.isFinite(abstentionDistance) || abstentionDistance < 0d || abstentionDistance > 2d)) {
            throw new IllegalStateException(
                    "app.preferences.retrieval.max-distance-for-abstention must be between 0 and 2");
        }
        Double minScore = retrieval.parsedMinRerankScore();
        if (minScore != null && !Double.isFinite(minScore)) {
            throw new IllegalStateException(
                    "app.preferences.retrieval.min-rerank-score must be a finite number");
        }
        if (retrieval.getOverallTimeout() == null
                || retrieval.getOverallTimeout().isZero()
                || retrieval.getOverallTimeout().isNegative()) {
            throw new IllegalStateException("app.preferences.retrieval.overall-timeout must be positive");
        }
        String fallback = retrieval.getFallbackPolicy();
        if (fallback != null
                && !fallback.isBlank()
                && !"NONE".equalsIgnoreCase(fallback.trim())
                && !"EMBEDDING_ONLY".equalsIgnoreCase(fallback.trim())) {
            throw new IllegalStateException(
                    "app.preferences.retrieval.fallback-policy must be NONE or EMBEDDING_ONLY");
        }
    }

    private void validateRetrievalStrategy() {
        PreferenceProperties.Retrieval retrieval = preferences.getRetrieval();
        String strategy = retrieval.getStrategy();
        if (strategy == null || strategy.isBlank() || "embedding-only-v1".equalsIgnoreCase(strategy.trim())) {
            if (retrieval.getFallbackPolicy() != null
                    && "EMBEDDING_ONLY".equalsIgnoreCase(retrieval.getFallbackPolicy().trim())) {
                throw new IllegalStateException(
                        "EMBEDDING_ONLY fallback applies only to embedding-reranker-abstention-v1");
            }
            return;
        }
        if (!"embedding-reranker-abstention-v1".equalsIgnoreCase(strategy.trim())) {
            throw new IllegalStateException(
                    "Unknown preference retrieval strategy: " + strategy
                            + ". Supported: embedding-only-v1, embedding-reranker-abstention-v1");
        }
        if (!preferences.getRerank().isEnabled()) {
            throw new IllegalStateException(
                    "embedding-reranker-abstention-v1 requires app.preferences.rerank.enabled=true");
        }
        if (retrieval.parsedMaxDistanceForAbstention() == null) {
            throw new IllegalStateException(
                    "embedding-reranker-abstention-v1 requires max-distance-for-abstention. "
                            + "Milestone 5 values are not defaults and must be set explicitly after review");
        }
        if (retrieval.parsedMinRerankScore() == null) {
            throw new IllegalStateException(
                    "embedding-reranker-abstention-v1 requires min-rerank-score. "
                            + "Milestone 5 values are not defaults and must be set explicitly after review");
        }
    }

    private void validateRerank() {
        PreferenceProperties.Rerank rerank = preferences.getRerank();
        if (rerank == null || !rerank.isEnabled()) {
            return;
        }
        String baseUrl = rerank.getBaseUrl();
        if (baseUrl == null || !(baseUrl.startsWith("http://") || baseUrl.startsWith("https://"))) {
            throw new IllegalStateException(
                    "Cross-encoder base URL must start with http:// or https://");
        }
        String model = rerank.getModel();
        if (model == null || model.isBlank() || model.length() > 64) {
            throw new IllegalStateException("Cross-encoder model must be set. bge-reranker-v2-m3 is the local model");
        }
        if (rerank.getBatchSize() < 1 || rerank.getBatchSize() > 32) {
            throw new IllegalStateException("Cross-encoder batch size must be from 1 to 32");
        }
        if (rerank.getTimeout() == null || rerank.getTimeout().isZero() || rerank.getTimeout().isNegative()) {
            throw new IllegalStateException("Cross-encoder timeout must be positive");
        }
        if (rerank.getCandidateLimit() < 1 || rerank.getCandidateLimit() > 50) {
            throw new IllegalStateException("Cross-encoder candidate limit must be from 1 to 50");
        }
        if (rerank.getMaxAttempts() < 1 || rerank.getMaxAttempts() > 3) {
            throw new IllegalStateException("Cross-encoder max attempts must be from 1 to 3");
        }
    }

    private void validateOllama() {
        PreferenceProperties.Embedding embedding = preferences.getEmbedding();
        String model = embedding.getModel();
        if (model == null || model.isBlank() || model.length() > 64 || "text-embedding-3-small".equals(model)) {
            throw new IllegalStateException("Ollama embedding model must be set. bge-m3 is the local model");
        }
        if (embedding.getDimensions() < 1) {
            throw new IllegalStateException("Ollama embedding dimensions must be positive");
        }
        if ("bge-m3".equals(model) && embedding.getDimensions() != 1024) {
            throw new IllegalStateException("bge-m3 embeddings are 1024 dimensions");
        }
        String baseUrl = embedding.getBaseUrl();
        if (baseUrl == null || !(baseUrl.startsWith("http://") || baseUrl.startsWith("https://"))) {
            throw new IllegalStateException("Ollama base URL must start with http:// or https://");
        }
    }
}
