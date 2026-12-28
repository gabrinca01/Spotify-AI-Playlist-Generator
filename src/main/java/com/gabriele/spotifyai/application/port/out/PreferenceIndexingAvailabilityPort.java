package com.gabriele.spotifyai.application.port.out;

/**
 * Whether a queued preference memory will be picked up by the indexing worker.
 */
public interface PreferenceIndexingAvailabilityPort {

    /**
     * @return {@code true} when indexing and the background worker are both enabled
     */
    boolean canQueueReindex();
}
