package com.gabriele.spotifyai.application.dto.result;

/**
 * Explicit outcome of preference-memory retrieval.
 *
 * <p>{@link #FOUND} and {@link #NO_RELEVANT_PREFERENCES} are successful retrievals.
 * {@link #RETRIEVAL_UNAVAILABLE} is an infrastructure failure and must not be treated
 * as an empty successful search.
 */
public enum PreferenceRetrievalStatus {
    FOUND,
    NO_RELEVANT_PREFERENCES,
    RETRIEVAL_UNAVAILABLE
}
