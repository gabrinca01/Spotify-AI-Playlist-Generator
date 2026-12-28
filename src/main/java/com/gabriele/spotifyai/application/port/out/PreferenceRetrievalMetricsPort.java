package com.gabriele.spotifyai.application.port.out;

import com.gabriele.spotifyai.application.dto.result.PreferenceRetrievalStatus;

import java.time.Duration;

/**
 * Retrieval observability. Labels must stay low-cardinality: strategy id and
 * outcome only. Never user ids, queries, preference text, or memory ids.
 */
public interface PreferenceRetrievalMetricsPort {

    void recordRetrieval(String strategyId, PreferenceRetrievalStatus status, Duration total);

    void recordEmbedding(Duration duration, boolean success);

    void recordVectorSearch(Duration duration, boolean success);

    void recordRerank(Duration duration, boolean success, int candidateCount);

    void recordFallback(String strategyId);

    void recordTimeout(String stage);
}
