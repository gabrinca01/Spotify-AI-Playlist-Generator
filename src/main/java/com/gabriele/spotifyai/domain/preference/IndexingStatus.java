package com.gabriele.spotifyai.domain.preference;

/**
 * Whether a canonical preference has a stored embedding.
 *
 * <p>Only a {@link ConfirmationStatus#CONFIRMED} memory may leave
 * {@link #NOT_APPLICABLE}. The text itself stays readable in every state.
 */
public enum IndexingStatus {
    /** Pending or rejected suggestions are never sent to the embedding provider. */
    NOT_APPLICABLE,
    /** Confirmed and waiting for a worker to claim it. */
    PENDING,
    /** A worker holds the claim. A crashed worker is recovered after the lease expires. */
    PROCESSING,
    /** An embedding is stored for the current text. */
    INDEXED,
    /** The last attempt failed. A later poll may retry it. */
    FAILED
}
