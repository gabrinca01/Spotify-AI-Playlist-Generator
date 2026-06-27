package com.gabriele.spotifyai.infrastructure.security;

import com.gabriele.spotifyai.domain.user.OAuthToken;
import com.gabriele.spotifyai.domain.user.User;
import com.gabriele.spotifyai.infrastructure.adapter.spotify.SpotifyApiPaths;
import com.gabriele.spotifyai.infrastructure.config.properties.SpotifyProperties;
import com.gabriele.spotifyai.shared.exception.SpotifyApiException;
import com.gabriele.spotifyai.shared.exception.UnauthorizedException;
import com.gabriele.spotifyai.shared.config.FullApplicationOnly;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import java.time.Instant;
import java.util.Map;

/**
 * Refreshes Spotify access tokens via the token endpoint.
 *
 * <p>Per <a href="https://developer.spotify.com/documentation/web-api/tutorials/refreshing-tokens">
 * refreshing tokens</a>:
 * <ul>
 *   <li>POST {@code https://accounts.spotify.com/api/token}</li>
 *   <li>{@code grant_type=refresh_token}</li>
 *   <li>Client Secret used only server-side in this request</li>
 * </ul>
 *
 * <p>When refresh fails (revoked/expired refresh token), signals re-authorization —
 * never retry refresh in a loop.
 */
@Slf4j
@FullApplicationOnly
@Service
@RequiredArgsConstructor
public class SpotifyTokenRefreshService {

    @Value("${spring.security.oauth2.client.registration.spotify.client-id}")
    private String clientId;

    @Value("${spring.security.oauth2.client.registration.spotify.client-secret}")
    private String clientSecret;

    private final RestClient.Builder restClientBuilder;

    /**
     * Exchanges a refresh token for a new access token.
     *
     * @param refreshToken the user's refresh token (never log)
     * @return new OAuth token with updated expiry
     * @throws UnauthorizedException if refresh token is invalid — user must re-authorize
     */
    public OAuthToken refresh(String refreshToken) {
        // TODO: implement token response mapping (access_token, expires_in, refresh_token)
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("grant_type", "refresh_token");
        form.add("refresh_token", refreshToken);
        form.add("client_id", clientId);
        form.add("client_secret", clientSecret);

        try {
            Map<String, Object> response = restClientBuilder.build()
                    .post()
                    .uri(SpotifyApiPaths.TOKEN_URI)
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .body(form)
                    .retrieve()
                    .body(Map.class);

            if (response == null) {
                throw new SpotifyApiException(502, "Empty token refresh response");
            }
            // TODO: map response to OAuthToken — handle missing refresh_token (Spotify may omit)
            return new OAuthToken(
                    (String) response.get("access_token"),
                    (String) response.getOrDefault("refresh_token", refreshToken),
                    Instant.now().plusSeconds(((Number) response.get("expires_in")).longValue()),
                    (String) response.getOrDefault("token_type", "Bearer"));
        } catch (RestClientResponseException ex) {
            log.warn("Spotify token refresh failed: status={}", ex.getStatusCode().value());
            throw new UnauthorizedException(
                    "Spotify session expired — please log in again");
        }
    }

    /**
     * Refreshes the user's token and updates the aggregate.
     *
     * @param user the user to refresh
     * @return valid access token
     */
    public OAuthToken refreshAndUpdate(User user) {
        OAuthToken current = user.requireValidToken();
        if (!current.canRefresh()) {
            throw new UnauthorizedException("Spotify session expired — please log in again");
        }
        OAuthToken refreshed = refresh(current.refreshToken());
        user.updateToken(refreshed);
        return refreshed;
    }
}
