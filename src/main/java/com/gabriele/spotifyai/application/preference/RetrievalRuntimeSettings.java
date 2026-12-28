package com.gabriele.spotifyai.application.preference;

import java.time.Duration;

/**
 * Application-facing retrieval settings. Built in infrastructure configuration so
 * application services never import PreferenceProperties.
 *
 * <p>Experimental abstention thresholds stay null unless explicitly configured.
 * Milestone 5 numbers are not injected automatically.
 */
public record RetrievalRuntimeSettings(
        RetrievalStrategyId strategy,
        Duration overallTimeout,
        FallbackPolicy fallbackPolicy,
        Double maxCosineDistance,
        Double maxDistanceForAbstention,
        Double minRerankScore,
        int rerankCandidateLimit,
        boolean rerankRequired) {

    public RetrievalRuntimeSettings {
        if (strategy == null) {
            strategy = RetrievalStrategyId.EMBEDDING_ONLY_V1;
        }
        if (overallTimeout == null || overallTimeout.isZero() || overallTimeout.isNegative()) {
            overallTimeout = Duration.ofSeconds(20);
        }
        if (fallbackPolicy == null) {
            fallbackPolicy = FallbackPolicy.NONE;
        }
        if (rerankCandidateLimit < 1 || rerankCandidateLimit > 50) {
            throw new IllegalArgumentException("rerankCandidateLimit must be from 1 to 50");
        }
    }

    public static RetrievalRuntimeSettings embeddingOnly(Double maxCosineDistance) {
        return new RetrievalRuntimeSettings(
                RetrievalStrategyId.EMBEDDING_ONLY_V1,
                Duration.ofSeconds(20),
                FallbackPolicy.NONE,
                maxCosineDistance,
                null,
                null,
                24,
                false);
    }

    public enum FallbackPolicy {
        /** Provider failures become RETRIEVAL_UNAVAILABLE. */
        NONE,
        /**
         * If the experimental reranker fails, continue with embedding-only acceptance
         * rules. Must be selected explicitly.
         */
        EMBEDDING_ONLY
    }
}
