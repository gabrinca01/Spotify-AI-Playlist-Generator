package com.gabriele.spotifyai.infrastructure.adapter.spotify;

import com.gabriele.spotifyai.application.port.out.SpotifyProfilePort;
import com.gabriele.spotifyai.domain.user.SpotifyProfile;
import com.gabriele.spotifyai.infrastructure.adapter.spotify.dto.SpotifyUserProfileResponse;
import com.gabriele.spotifyai.infrastructure.adapter.spotify.mapper.SpotifyProfileMapper;
import com.gabriele.spotifyai.shared.exception.UnauthorizedException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientService;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.core.OAuth2AccessToken;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

/**
 * Fetches the authenticated user's Spotify profile via {@code GET /me}.
 *
 * <p>Uses the OAuth2 access token from the Spring Security session.
 * Does not persist tokens — session-scoped only for this vertical slice.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SpotifyProfileAdapter implements SpotifyProfilePort {

    private static final String SPOTIFY_REGISTRATION_ID = "spotify";

    private final RestClient spotifyRestClient;
    private final OAuth2AuthorizedClientService authorizedClientService;
    private final SpotifyProfileMapper spotifyProfileMapper;
    private final SpotifyApiErrorHandler spotifyApiErrorHandler;

    @Override
    public SpotifyProfile fetchCurrentUserProfile() {
        OAuth2AccessToken accessToken = resolveAccessToken();
        try {
            SpotifyUserProfileResponse response = spotifyRestClient.get()
                    .uri(SpotifyApiPaths.CURRENT_USER)
                    .headers(headers -> headers.setBearerAuth(accessToken.getTokenValue()))
                    .retrieve()
                    .body(SpotifyUserProfileResponse.class);

            if (response == null || response.id() == null) {
                log.error("Spotify profile retrieval returned empty response");
                throw new UnauthorizedException("Unable to retrieve Spotify profile");
            }

            log.debug("Spotify profile retrieved for userId={}", response.id());
            return spotifyProfileMapper.toDomain(response);
        } catch (RestClientResponseException ex) {
            log.error("Spotify profile retrieval failed: status={}", ex.getStatusCode().value());
            throw spotifyApiErrorHandler.handle(ex);
        }
    }

    private OAuth2AccessToken resolveAccessToken() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (!(authentication instanceof OAuth2AuthenticationToken oauthToken)) {
            throw new UnauthorizedException("Authentication required");
        }

        OAuth2AuthorizedClient authorizedClient = authorizedClientService.loadAuthorizedClient(
                SPOTIFY_REGISTRATION_ID,
                oauthToken.getName());

        if (authorizedClient == null || authorizedClient.getAccessToken() == null) {
            throw new UnauthorizedException("Spotify access token not available — please log in again");
        }

        OAuth2AccessToken accessToken = authorizedClient.getAccessToken();
        if (accessToken.getTokenValue() == null || accessToken.getTokenValue().isBlank()) {
            throw new UnauthorizedException("Spotify access token not available — please log in again");
        }

        return accessToken;
    }
}
