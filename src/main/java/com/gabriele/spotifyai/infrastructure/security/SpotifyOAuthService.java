package com.gabriele.spotifyai.infrastructure.security;

import com.gabriele.spotifyai.application.port.out.UserRepositoryPort;
import com.gabriele.spotifyai.domain.user.OAuthToken;
import com.gabriele.spotifyai.domain.user.User;
import com.gabriele.spotifyai.shared.exception.UnauthorizedException;
import com.gabriele.spotifyai.shared.config.FullApplicationOnly;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * Manages Spotify OAuth2 token lifecycle for authenticated users.
 *
 * <p>Authorization: Authorization Code with PKCE (Spring Security default) on a secure backend.
 * Client Secret never leaves the server.
 *
 * <p>When refresh token expires, throws {@link UnauthorizedException} so the client
 * can redirect to {@code /oauth2/authorization/spotify}.
 *
 * @see <a href="https://developer.spotify.com/documentation/web-api/tutorials/code-pkce-flow">PKCE flow</a>
 * @see <a href="https://developer.spotify.com/documentation/web-api/tutorials/refreshing-tokens">Refreshing tokens</a>
 */
@Slf4j
@FullApplicationOnly
@Service
@RequiredArgsConstructor
public class SpotifyOAuthService {

    private final SpotifyTokenRefreshService tokenRefreshService;
    private final UserRepositoryPort userRepositoryPort;

    /**
     * Ensures the user has a valid access token, refreshing if necessary.
     *
     * @param user the user whose token to validate
     * @return a valid OAuth token
     * @throws UnauthorizedException if refresh token is invalid — user must re-authorize
     */
    public OAuthToken ensureValidToken(User user) {
        OAuthToken token = user.requireValidToken();
        if (token.isExpired() && token.canRefresh()) {
            log.info("Refreshing expired Spotify token for user={}", user.getId());
            OAuthToken refreshed = tokenRefreshService.refresh(token.refreshToken());
            user.updateToken(refreshed);
            userRepositoryPort.save(user);
            return refreshed;
        }
        if (token.isExpired()) {
            throw new UnauthorizedException("Spotify session expired — please log in again");
        }
        return token;
    }

    /**
     * Extracts the authenticated user's internal ID from the security context.
     *
     * @return the user ID string
     */
    public String getCurrentUserId() {
        // TODO: extract from OAuth2AuthenticationToken / custom UserPrincipal
        return null;
    }
}
