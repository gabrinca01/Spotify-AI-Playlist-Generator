package com.gabriele.spotifyai.application.service;

import com.gabriele.spotifyai.application.port.out.OAuthSessionPort;
import com.gabriele.spotifyai.domain.user.OAuthToken;
import com.gabriele.spotifyai.shared.exception.AuthenticationFailedException;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;

/**
 * Application service for OAuth session token material.
 *
 * <p>Translates infrastructure session data into domain {@link OAuthToken} value objects.
 */
@Service
@Profile("!test")
@RequiredArgsConstructor
public class OAuthService {

    private final OAuthSessionPort oauthSessionPort;

    /**
     * Builds a domain OAuth token from the active browser session.
     *
     * @return domain token value object
     */
    public OAuthToken currentSessionToken() {
        OAuthSessionPort.OAuthSessionTokens sessionTokens = oauthSessionPort.getCurrentTokens();
        if (sessionTokens.accessToken() == null || sessionTokens.accessToken().isBlank()) {
            throw new AuthenticationFailedException("OAuth access token missing from session");
        }
        if (sessionTokens.expiresAt() == null) {
            throw new AuthenticationFailedException("OAuth token expiry missing from session");
        }
        String tokenType = sessionTokens.tokenType() != null ? sessionTokens.tokenType() : "Bearer";
        return new OAuthToken(
                sessionTokens.accessToken(),
                sessionTokens.refreshToken(),
                sessionTokens.expiresAt(),
                tokenType);
    }
}
