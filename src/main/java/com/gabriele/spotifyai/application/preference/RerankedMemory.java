package com.gabriele.spotifyai.application.preference;

/**
 * Cross-encoder score for one candidate.
 *
 * <p>{@code score} is the model's relevance logit or the server's raw relevance
 * value. A higher score is more relevant. It is not a probability. {@code originalRank}
 * is the rank before reranking, so equal scores can keep that order.
 */
public record RerankedMemory(String memoryId, double score, int originalRank) {
}
