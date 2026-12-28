package com.gabriele.spotifyai.domain.preference;

/**
 * Whether the user has approved a free-text preference memory.
 *
 * <p>Only {@link #CONFIRMED} memories may ever be used for personalization or indexed.
 */
public enum ConfirmationStatus {
    PENDING,
    CONFIRMED,
    REJECTED
}
