package com.gabriele.spotifyai.infrastructure.config;

import com.gabriele.spotifyai.application.preference.IndexingRetryPolicy;
import com.gabriele.spotifyai.application.preference.RetrievalDistanceCutoff;
import com.gabriele.spotifyai.application.preference.RetrievalRuntimeSettings;
import com.gabriele.spotifyai.application.preference.RetrievalRuntimeSettings.FallbackPolicy;
import com.gabriele.spotifyai.application.preference.RetrievalStrategyId;
import com.gabriele.spotifyai.infrastructure.config.properties.PreferenceProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

/**
 * Clock and retry policy used by preference indexing. These beans do not open a
 * provider client and do not start the worker.
 */
@Configuration
public class PreferenceIndexingConfiguration {

    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }

    @Bean
    IndexingRetryPolicy indexingRetryPolicy(PreferenceProperties preferences) {
        PreferenceProperties.Indexing indexing = preferences.getIndexing();
        return new IndexingRetryPolicy(
                indexing.getMaxAttempts(),
                indexing.getInitialRetryDelay(),
                indexing.getMaxRetryDelay());
    }

    /**
     * Blank configuration leaves the cutoff off. An out-of-range value fails startup.
     * The guard reports the same rule. This bean does not choose a model-specific default.
     */
    @Bean
    RetrievalDistanceCutoff retrievalDistanceCutoff(PreferenceProperties preferences) {
        return new RetrievalDistanceCutoff(preferences.getRetrieval().parsedMaxCosineDistance());
    }

    /**
     * Central retrieval settings for application services. Milestone 5 thresholds are
     * never injected unless explicitly present in configuration.
     */
    @Bean
    RetrievalRuntimeSettings retrievalRuntimeSettings(PreferenceProperties preferences) {
        PreferenceProperties.Retrieval retrieval = preferences.getRetrieval();
        PreferenceProperties.Rerank rerank = preferences.getRerank();
        RetrievalStrategyId strategy = RetrievalStrategyId.fromConfig(retrieval.getStrategy());
        FallbackPolicy fallback = parseFallback(retrieval.getFallbackPolicy());
        boolean rerankRequired = strategy == RetrievalStrategyId.EMBEDDING_RERANKER_ABSTENTION_V1;
        int candidateLimit = rerank.getCandidateLimit() < 1 ? 24 : rerank.getCandidateLimit();
        return new RetrievalRuntimeSettings(
                strategy,
                retrieval.getOverallTimeout(),
                fallback,
                retrieval.parsedMaxCosineDistance(),
                retrieval.parsedMaxDistanceForAbstention(),
                retrieval.parsedMinRerankScore(),
                candidateLimit,
                rerankRequired);
    }

    private static FallbackPolicy parseFallback(String raw) {
        if (raw == null || raw.isBlank() || "NONE".equalsIgnoreCase(raw.trim())) {
            return FallbackPolicy.NONE;
        }
        if ("EMBEDDING_ONLY".equalsIgnoreCase(raw.trim())) {
            return FallbackPolicy.EMBEDDING_ONLY;
        }
        throw new IllegalArgumentException(
                "app.preferences.retrieval.fallback-policy must be NONE or EMBEDDING_ONLY");
    }
}
