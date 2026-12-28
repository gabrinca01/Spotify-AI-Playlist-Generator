package com.gabriele.spotifyai.application.preference;

/**
 * Stable identifiers for preference retrieval strategies.
 *
 * <p>{@link #EMBEDDING_ONLY_V1} is the safe production default. Experimental
 * identifiers exist for opt-in configuration and must not become defaults from
 * Milestone 5 synthetic results alone.
 */
public enum RetrievalStrategyId {
    /** BGE-M3 (or configured embedder) + optional cosine cutoff. No reranker. */
    EMBEDDING_ONLY_V1("embedding-only-v1"),
    /**
     * Experimental: embedding retrieval, local cross-encoder, and joint abstention.
     * Requires explicit thresholds. Not a production default.
     */
    EMBEDDING_RERANKER_ABSTENTION_V1("embedding-reranker-abstention-v1");

    private final String id;

    RetrievalStrategyId(String id) {
        this.id = id;
    }

    public String id() {
        return id;
    }

    public static RetrievalStrategyId fromConfig(String raw) {
        if (raw == null || raw.isBlank() || EMBEDDING_ONLY_V1.id.equalsIgnoreCase(raw.trim())) {
            return EMBEDDING_ONLY_V1;
        }
        if (EMBEDDING_RERANKER_ABSTENTION_V1.id.equalsIgnoreCase(raw.trim())) {
            return EMBEDDING_RERANKER_ABSTENTION_V1;
        }
        throw new IllegalArgumentException(
                "Unknown preference retrieval strategy: " + raw
                        + ". Supported: embedding-only-v1, embedding-reranker-abstention-v1");
    }
}
