package com.gabriele.spotifyai.application.port.out;

/**
 * Application-facing feature flags.
 *
 * <p>Keeps use cases free of infrastructure {@code @ConfigurationProperties} types.
 * Bound values are supplied by an infrastructure adapter.
 */
public interface FeatureFlagsPort {

    boolean isAiRefinementEnabled();

    boolean isConversationalHistoryEnabled();
}
