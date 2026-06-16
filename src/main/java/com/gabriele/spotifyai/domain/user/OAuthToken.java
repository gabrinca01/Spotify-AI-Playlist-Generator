package com.gabriele.spotifyai.domain.user;

import java.time.Instant;
import java.util.Objects;

/**
 * Value object representing Spotify OAuth2 token credentials for a user.
 *
 * <p>Encapsulates access and refresh tokens with expiry metadata.
 * Never log token values — use {@link #isExpired()} for diagnostics.
 *
 * @param accessToken  the OAuth2 access token
 * @param refreshToken the OAuth2 refresh token
 * @param expiresAt    the instant when the access token expires
 * @param tokenType    the token type (typically "Bearer")
 */
public record OAuthToken(
        String accessToken,
        String refreshToken,
        Instant expiresAt,
        String tokenType) {

    public OAuthToken {
        Objects.requireNonNull(accessToken, "Access token must not be null");
        Objects.requireNonNull(expiresAt, "Expiry must not be null");
    }

    /**
     * Determines whether the access token has expired.
     *
     * @return true if the token is expired or about to expire within buffer
     */
    public boolean isExpired() {
        // TODO: add configurable expiry buffer (e.g. 60 seconds before expiry)
        return Instant.now().isAfter(expiresAt);
    }

    /**
     * Determines whether a refresh token is available.
     *
     * @return true if refresh token is present
     */
    public boolean canRefresh() {
        return refreshToken != null && !refreshToken.isBlank();
    }
}
