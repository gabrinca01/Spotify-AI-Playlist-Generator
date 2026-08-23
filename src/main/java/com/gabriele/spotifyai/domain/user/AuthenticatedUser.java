package com.gabriele.spotifyai.domain.user;

/**
 * Domain representation of the currently authenticated application user.
 *
 * <p>Combines the internal {@link UserId} with the Spotify profile snapshot
 * exposed to use cases and API consumers.
 *
 * @param userId  internal application user identifier
 * @param profile the user's Spotify profile snapshot
 */
public record AuthenticatedUser(UserId userId, SpotifyProfile profile) {

    /**
     * Creates an authenticated user from a persisted {@link User} aggregate.
     *
     * @param user the domain user
     * @return an {@link AuthenticatedUser}
     */
    public static AuthenticatedUser from(User user) {
        return new AuthenticatedUser(user.getId(), user.toSpotifyProfile());
    }

    /**
     * @deprecated Prefer {@link #from(User)} for production flows with persisted users.
     */
    @Deprecated
    public static AuthenticatedUser of(SpotifyProfile profile) {
        return new AuthenticatedUser(null, profile);
    }
}
