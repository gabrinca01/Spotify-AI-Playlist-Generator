package com.gabriele.spotifyai.domain.user;

import lombok.Builder;

/**
 * Value object representing the authenticated user's Spotify profile.
 *
 * <p>Fields such as {@code email} and {@code country} are only populated when
 * the corresponding scopes are granted ({@code user-read-email}, {@code user-read-private}).
 * This vertical slice requests playlist-modify scopes only, so those fields may be null.
 */
@Builder
public record SpotifyProfile(
        String spotifyUserId,
        String displayName,
        String email,
        String country,
        String profileImageUrl) {
}
