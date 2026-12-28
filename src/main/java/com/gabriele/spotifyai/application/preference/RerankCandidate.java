package com.gabriele.spotifyai.application.preference;

/**
 * One retrieved preference sent to an experimental cross-encoder.
 *
 * <p>{@code originalRank} is the 1-based BGE-M3 order. The text is the confirmed
 * preference. Callers must not log it or store the query beside it.
 */
public record RerankCandidate(String memoryId, String content, int originalRank) {
}
