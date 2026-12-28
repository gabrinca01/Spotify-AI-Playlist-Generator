package com.gabriele.spotifyai.application.preference;

/**
 * Optional inclusive cosine-distance cutoff for preference search.
 *
 * <p>Null means the cutoff is off and every neighbour returned by the search is kept.
 * A configured value is from 0 to 2. It is specific to the embedding model that
 * produced the distances. It is not a probability and it is not chosen here.
 */
public final class RetrievalDistanceCutoff {

    private final Double maxCosineDistance;

    public RetrievalDistanceCutoff(Double maxCosineDistance) {
        if (maxCosineDistance != null
                && (!Double.isFinite(maxCosineDistance) || maxCosineDistance < 0d || maxCosineDistance > 2d)) {
            throw new IllegalArgumentException("max cosine distance must be between 0 and 2");
        }
        this.maxCosineDistance = maxCosineDistance;
    }

    public static RetrievalDistanceCutoff none() {
        return new RetrievalDistanceCutoff(null);
    }

    public Double maxCosineDistance() {
        return maxCosineDistance;
    }
}
