package com.gabriele.spotifyai.infrastructure.security;

import com.gabriele.spotifyai.domain.user.OAuthToken;
import com.gabriele.spotifyai.domain.user.User;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * Manages Spotify OAuth2 token lifecycle.
 *
 * <p>OAuth flow:
 * <ol>
 *   <li>User clicks "Login with Spotify" → redirected to Spotify authorization</li>
 *   <li>Spotify redirects back with authorization code</li>
 *   <li>Spring Security exchanges code for access + refresh tokens</li>
 *   <li>Tokens persisted encrypted via UserRepositoryPort</li>
 * </ol>
 *
 * <p>Token refresh flow:
 * <ol>
 *   <li>Before Spotify API call, check token expiry via {@link OAuthToken#isExpired()}</li>
 *   <li>If expired, call Spotify token endpoint with refresh_token grant</li>
 *   <li>Update stored tokens atomically</li>
 *   <li>Retry original API call with new access token</li>
 * </ol>
 *
 * <p>Never log access or refresh token values.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SpotifyOAuthService {

    /**
     * Ensures the user has a valid access token, refreshing if necessary.
     *
     * @param user the user whose token to validate
     * @return a valid OAuth token
     */
    public OAuthToken ensureValidToken(User user) {
        OAuthToken token = user.requireValidToken();
        if (token.isExpired() && token.canRefresh()) {
            log.info("Refreshing expired token for user={}", user.getId());
            // TODO: call SpotifyClientPort.refreshToken(), update user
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
