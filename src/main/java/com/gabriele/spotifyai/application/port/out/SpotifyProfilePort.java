package com.gabriele.spotifyai.application.port.out;

import com.gabriele.spotifyai.domain.user.SpotifyProfile;

/**
 * Outbound port for fetching the current user's profile from the Spotify Web API.
 *
 * <p>Implemented by {@code SpotifyProfileAdapter} in the infrastructure layer.
 * The access token is obtained from the security context — not passed through the application layer.
 */
public interface SpotifyProfilePort {

    /**
     * Fetches the authenticated user's profile via {@code GET /me}.
     *
     * @return the Spotify profile
     */
    SpotifyProfile fetchCurrentUserProfile();
}
