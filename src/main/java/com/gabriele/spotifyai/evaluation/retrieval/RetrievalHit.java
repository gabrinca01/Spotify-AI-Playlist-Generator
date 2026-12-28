package com.gabriele.spotifyai.evaluation.retrieval;

/**
 * One retrieved label and its cosine distance.
 *
 * <p>{@code cosineDistance} is null when the ranking was scripted and no distance
 * was measured. A smaller distance is closer. It is not a probability.
 */
public record RetrievalHit(String memoryId, Double cosineDistance) {
}
