package com.gabriele.spotifyai.application.port.in;

import com.gabriele.spotifyai.domain.user.AuthenticatedUser;

/**
 * Inbound port for completing Spotify OAuth login and provisioning local users.
 */
public interface ProcessOAuthLoginUseCase {

    /**
     * Completes the OAuth login flow: profile retrieval, user upsert, credential persistence.
     *
     * <p>Must be invoked while the OAuth2 session is active (during the success callback).
     *
     * @return the authenticated application user
     */
    AuthenticatedUser completeLogin();
}
