package com.gabriele.spotifyai.infrastructure.config.properties;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

/**
 * Preference embedding, indexing and retrieval settings. All three stay off
 * unless their own flag is set, so a missing OpenAI key does not affect Groq chat.
 * Retrieval does not start the indexing worker.
 *
 * <p>Experimental Milestone 5 abstention thresholds are never defaulted here.
 * They must be set explicitly when selecting {@code embedding-reranker-abstention-v1}.
 */
@Getter
@Setter
@ConfigurationProperties(prefix = "app.preferences")
public class PreferenceProperties {

    private Embedding embedding = new Embedding();
    private Indexing indexing = new Indexing();
    private Retrieval retrieval = new Retrieval();
    private Rerank rerank = new Rerank();

    @Getter
    @Setter
    public static class Embedding {
        private boolean enabled = false;
        /** {@code openai} or {@code ollama}. Chat stays on Groq either way. */
        private String provider = "openai";
        private String model = "text-embedding-3-small";
        private int dimensions = 1536;
        /** Used when {@code provider} is {@code ollama}. */
        private String baseUrl = "http://localhost:11434";
        private Duration timeout = Duration.ofSeconds(30);
        /** Bounded retries for transient provider failures. */
        private int maxAttempts = 2;
    }

    @Getter
    @Setter
    public static class Indexing {
        private boolean enabled = false;
        /** Background poll. Stays off unless this is set as well as {@link #enabled}. */
        private boolean workerEnabled = false;
        private Duration scheduleDelay = Duration.ofSeconds(30);
        private int maxAttempts = 3;
        private int batchSize = 10;
        /** A PROCESSING row older than this is treated as abandoned. */
        private Duration processingLease = Duration.ofMinutes(2);
        private Duration initialRetryDelay = Duration.ofSeconds(30);
        private Duration maxRetryDelay = Duration.ofMinutes(10);
    }

    @Getter
    @Setter
    public static class Retrieval {
        /** Semantic search. Independent of {@link Indexing#workerEnabled}. */
        private boolean enabled = false;
        /**
         * Stable strategy id. Default {@code embedding-only-v1}. Experimental
         * {@code embedding-reranker-abstention-v1} requires rerank.enabled and
         * explicit abstention thresholds. Milestone 5 numbers are not defaults.
         */
        private String strategy = "embedding-only-v1";
        /** Hard ceiling for one retrieve() call across embed, search and optional rerank. */
        private Duration overallTimeout = Duration.ofSeconds(20);
        /**
         * {@code NONE} (default) or {@code EMBEDDING_ONLY}. The latter is only valid
         * for the experimental strategy and must be selected explicitly.
         */
        private String fallbackPolicy = "NONE";
        /**
         * Inclusive cosine-distance cutoff for embedding-only-v1. Blank disables it.
         * Specific to the embedding model. Leave unset until a held-out report is reviewed.
         */
        private String maxCosineDistance;
        /**
         * Experimental joint abstention distance ceiling. Blank means unset.
         * Required when strategy is embedding-reranker-abstention-v1.
         */
        private String maxDistanceForAbstention;
        /**
         * Experimental minimum cross-encoder score. Blank means unset.
         * Required when strategy is embedding-reranker-abstention-v1.
         */
        private String minRerankScore;

        public Double parsedMaxCosineDistance() {
            return parseOptionalFinite(maxCosineDistance);
        }

        public Double parsedMaxDistanceForAbstention() {
            return parseOptionalFinite(maxDistanceForAbstention);
        }

        public Double parsedMinRerankScore() {
            return parseOptionalFinite(minRerankScore);
        }

        private static Double parseOptionalFinite(String raw) {
            if (raw == null || raw.isBlank()) {
                return null;
            }
            try {
                double value = Double.parseDouble(raw.trim());
                return Double.isFinite(value) ? value : Double.NaN;
            } catch (NumberFormatException ex) {
                return Double.NaN;
            }
        }
    }

    /**
     * Local cross-encoder. Off by default. Required only when the experimental
     * retrieval strategy is selected. Never enabled solely because Milestone 5
     * reported strong synthetic results.
     */
    @Getter
    @Setter
    public static class Rerank {
        private boolean enabled = false;
        /** llama.cpp {@code llama-server --reranking}. Not the Ollama embedding port. */
        private String baseUrl = "http://127.0.0.1:11435";
        private String model = "bge-reranker-v2-m3";
        private String quantization = "unspecified";
        private int batchSize = 8;
        private Duration timeout = Duration.ofSeconds(60);
        private int candidateLimit = 24;
        private int maxAttempts = 2;
    }
}
