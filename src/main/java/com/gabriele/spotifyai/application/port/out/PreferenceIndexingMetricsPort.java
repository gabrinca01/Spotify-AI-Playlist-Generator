package com.gabriele.spotifyai.application.port.out;

/**
 * Aggregate counters for the preference indexing worker. No user id, preference text,
 * vector, or provider payload is attached as a label.
 */
public interface PreferenceIndexingMetricsPort {

    void recordIndexed();

    void recordFailure();

    void recordSkipped();

    void recordRequeued();

    void recordRecovered();
}
