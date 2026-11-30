package com.gabriele.spotifyai.application.port.out;

import com.gabriele.spotifyai.domain.user.OAuthToken;
import com.gabriele.spotifyai.domain.user.User;

/**
 * Provides a valid Spotify access token for an authenticated application user.
 *
 * <p>Refresh, persistence, and OAuth plumbing stay in infrastructure.
 * Callers never pass a user id from the LLM.
 */
public interface SpotifyCredentialsPort {

    /**
     * Returns a non-expired access token, refreshing and persisting when needed.
     *
     * @param user the authenticated user loaded by the application
     * @return a usable OAuth token
     */
    OAuthToken ensureValidToken(User user);
}
