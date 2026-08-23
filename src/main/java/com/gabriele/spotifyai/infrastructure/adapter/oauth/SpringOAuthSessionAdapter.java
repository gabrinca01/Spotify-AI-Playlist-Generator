package com.gabriele.spotifyai.infrastructure.adapter.oauth;

import com.gabriele.spotifyai.application.port.out.OAuthSessionPort;
import com.gabriele.spotifyai.shared.exception.AuthenticationFailedException;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientService;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.core.OAuth2AccessToken;
import org.springframework.security.oauth2.core.OAuth2RefreshToken;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.time.Instant;

/**
 * Reads OAuth2 token material from the Spring Security session.
 */
@Component
@Profile("!test")
@RequiredArgsConstructor
public class SpringOAuthSessionAdapter implements OAuthSessionPort {

    private static final String SPOTIFY_REGISTRATION_ID = "spotify";

    private final OAuth2AuthorizedClientService authorizedClientService;

    @Override
    public OAuthSessionTokens getCurrentTokens() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (!(authentication instanceof OAuth2AuthenticationToken oauthToken)) {
            throw new AuthenticationFailedException("OAuth session not available");
        }

        OAuth2AuthorizedClient authorizedClient = authorizedClientService.loadAuthorizedClient(
                SPOTIFY_REGISTRATION_ID,
                oauthToken.getName());

        if (authorizedClient == null || authorizedClient.getAccessToken() == null) {
            throw new AuthenticationFailedException("OAuth authorized client not found in session");
        }

        OAuth2AccessToken accessToken = authorizedClient.getAccessToken();
        OAuth2RefreshToken refreshToken = authorizedClient.getRefreshToken();
        Instant expiresAt = accessToken.getExpiresAt() != null
                ? accessToken.getExpiresAt()
                : Instant.now().plusSeconds(3600);

        return new OAuthSessionTokens(
                accessToken.getTokenValue(),
                refreshToken != null ? refreshToken.getTokenValue() : null,
                expiresAt,
                accessToken.getTokenType() != null ? accessToken.getTokenType().getValue() : "Bearer",
                oauthToken.getName());
    }
}
