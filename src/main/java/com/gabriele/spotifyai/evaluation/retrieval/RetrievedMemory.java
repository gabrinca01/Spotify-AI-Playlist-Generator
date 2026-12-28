package com.gabriele.spotifyai.evaluation.retrieval;

/**
 * A retrieved synthetic memory with its label and measured distance.
 *
 * <p>Rank is 1-based and follows retrieval order. {@code cosineDistance} is null
 * when the subject did not measure one.
 */
public record RetrievedMemory(String memoryId, int grade, int rank, Double cosineDistance) {
}
