package com.gabriele.spotifyai.evaluation.retrieval;

/**
 * One cross-encoder score already measured for a retrieved memory.
 *
 * <p>The value is a raw relevance score. A higher score is more relevant.
 * It is not a probability.
 */
public record RerankScore(String memoryId, double score) {
}
