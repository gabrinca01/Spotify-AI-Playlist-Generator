package com.gabriele.spotifyai.application.port.out;

/**
 * Observability for AI candidate selection (application-facing).
 *
 * <p>Keeps use cases free of Micrometer / infrastructure metric types.
 */
public interface AiSelectionObservabilityPort {

    void recordAccepted(int count);

    void recordRejected(int count);

    void recordFallback();
}
