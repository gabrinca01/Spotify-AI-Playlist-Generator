package com.gabriele.spotifyai.application.dto.result;

/**
 * Result of asking the indexer to process one preference memory.
 */
public enum PreferenceIndexingOutcome {
    /** This call claimed the memory, stored its vector, and marked it indexed. */
    INDEXED,
    /** A vector is already stored. The embedding provider was not called. */
    ALREADY_INDEXED,
    /** Another call holds the claim, or won it first. The provider was not called. */
    ALREADY_PROCESSING,
    /** The memory is missing a confirmation, or its last attempt failed and is not retried here. */
    NOT_ELIGIBLE,
    /** No memory exists with this id. */
    NOT_FOUND
}
