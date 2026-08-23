package com.gabriele.spotifyai.application.port.in;

import com.gabriele.spotifyai.domain.user.AuthenticatedUser;

/**
 * Inbound port for retrieving the currently authenticated Spotify user.
 */
public interface GetCurrentUserUseCase {

    /**
     * Returns the authenticated user's Spotify profile.
     *
     * @return the authenticated user
     * @throws com.gabriele.spotifyai.shared.exception.UnauthorizedException if not authenticated
     */
    AuthenticatedUser getCurrentUser();
}
