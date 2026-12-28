package com.gabriele.spotifyai.domain.preference;

/**
 * Where a free-text preference memory came from.
 *
 * <p>Every origin is an explicit user action. There is deliberately no origin for
 * preferences inferred from Spotify listening history, playlists or other Spotify Content.
 */
public enum PreferenceOrigin {
    /** Submitted through the onboarding form; confirmed by the submission itself. */
    ONBOARDING,
    /** "Remember this for future requests" text attached to feedback; starts as a pending suggestion. */
    EXPLICIT_FEEDBACK
}
