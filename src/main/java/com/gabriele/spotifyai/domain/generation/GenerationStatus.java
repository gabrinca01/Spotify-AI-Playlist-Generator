package com.gabriele.spotifyai.domain.generation;

/**
 * Lifecycle status of a playlist generation request.
 */
public enum GenerationStatus {

    /** Request received, awaiting AI intent extraction. */
    PENDING,

    /** AI intent extracted, searching Spotify. */
    PROCESSING,

    /** Playlist successfully created on Spotify. */
    COMPLETED,

    /** Generation failed due to business or integration error. */
    FAILED,

    /** User cancelled or request timed out. */
    CANCELLED
}
