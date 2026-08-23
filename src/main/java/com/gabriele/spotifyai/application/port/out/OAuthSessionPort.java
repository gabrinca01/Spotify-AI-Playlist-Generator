package com.gabriele.spotifyai.application.port.out;

import java.time.Instant;

/**
 * Outbound port for reading OAuth2 tokens from the active browser session.
 *
 * <p>Infrastructure reads Spring Security's {@code OAuth2AuthorizedClient}; the application
 * layer only sees token material required for persistence.
 */
public interface OAuthSessionPort {

    /**
     * Returns OAuth tokens from the current authenticated session.
     *
     * @return session token material
     */
    OAuthSessionTokens getCurrentTokens();

    /**
     * OAuth token material extracted from the active authorization session.
     *
     * @param accessToken   access token value
     * @param refreshToken  refresh token value (may be null)
     * @param expiresAt     access token expiry
     * @param tokenType     token type (typically {@code Bearer})
     * @param spotifyUserId principal name from the OAuth provider
     */
    record OAuthSessionTokens(
            String accessToken,
            String refreshToken,
            Instant expiresAt,
            String tokenType,
            String spotifyUserId) {
    }
}
