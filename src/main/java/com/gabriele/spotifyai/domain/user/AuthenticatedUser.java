package com.gabriele.spotifyai.domain.user;

/**
 * Domain representation of the currently authenticated Spotify user.
 *
 * <p>Thin wrapper around {@link SpotifyProfile} for use-case boundaries.
 * No persistence identity — authentication is session-scoped in this vertical slice.
 *
 * @param profile the user's Spotify profile
 */
public record AuthenticatedUser(SpotifyProfile profile) {

    /**
     * Creates an authenticated user from a Spotify profile.
     *
     * @param profile the profile value object
     * @return an {@link AuthenticatedUser}
     */
    public static AuthenticatedUser of(SpotifyProfile profile) {
        return new AuthenticatedUser(profile);
    }
}
