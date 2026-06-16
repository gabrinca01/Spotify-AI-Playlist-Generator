package com.gabriele.spotifyai.domain.user;

import lombok.Builder;
import lombok.Getter;

import java.time.Instant;
import java.util.Objects;

/**
 * User aggregate root representing an authenticated Spotify user.
 *
 * <p>Manages identity, Spotify profile linkage, and OAuth token lifecycle.
 * Business rules around token refresh belong here, not in infrastructure.
 */
@Getter
@Builder
public class User {

    private final UserId id;
    private final String spotifyUserId;
    private final String displayName;
    private final String email;
    private OAuthToken oauthToken;
    private final Instant createdAt;
    private Instant updatedAt;

    /**
     * Updates the OAuth token after refresh or re-authentication.
     *
     * @param newToken the refreshed token
     */
    public void updateToken(OAuthToken newToken) {
        Objects.requireNonNull(newToken, "Token must not be null");
        // TODO: validate token belongs to same Spotify user
        this.oauthToken = newToken;
        this.updatedAt = Instant.now();
    }

    /**
     * Returns a valid access token, triggering refresh if expired.
     *
     * <p>Domain expresses the requirement; infrastructure performs the refresh.
     *
     * @return the current valid OAuth token
     * @throws IllegalStateException if token is expired and cannot be refreshed
     */
    public OAuthToken requireValidToken() {
        if (oauthToken == null) {
            throw new IllegalStateException("User has no OAuth token");
        }
        if (oauthToken.isExpired() && !oauthToken.canRefresh()) {
            throw new IllegalStateException("OAuth token expired and cannot be refreshed");
        }
        return oauthToken;
    }
}
