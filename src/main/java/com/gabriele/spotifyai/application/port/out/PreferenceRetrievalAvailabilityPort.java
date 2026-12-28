package com.gabriele.spotifyai.application.port.out;

/**
 * Whether an authenticated user may search preference memories.
 *
 * <p>Independent of the indexing worker. A search does not start indexing.
 */
public interface PreferenceRetrievalAvailabilityPort {

    /**
     * @return {@code true} when semantic retrieval is enabled
     */
    boolean canSearch();
}
