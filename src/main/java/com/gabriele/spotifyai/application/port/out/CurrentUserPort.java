package com.gabriele.spotifyai.application.port.out;

import com.gabriele.spotifyai.domain.user.UserId;

/**
 * Outbound port for resolving the currently authenticated application user.
 */
public interface CurrentUserPort {

    /**
     * Returns the internal user identifier for the authenticated principal.
     *
     * @return the current user's ID
     */
    UserId getCurrentUserId();
}
