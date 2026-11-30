package com.gabriele.spotifyai.infrastructure.security;

import com.gabriele.spotifyai.application.port.out.CurrentUserPort;
import com.gabriele.spotifyai.application.port.out.SpotifyCredentialsPort;
import com.gabriele.spotifyai.application.port.out.UserRepositoryPort;
import com.gabriele.spotifyai.domain.user.OAuthToken;
import com.gabriele.spotifyai.domain.user.User;
import com.gabriele.spotifyai.shared.exception.UnauthorizedException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * Manages Spotify OAuth2 token lifecycle for authenticated users.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SpotifyOAuthService implements SpotifyCredentialsPort {

    private final SpotifyTokenRefreshService tokenRefreshService;
    private final UserRepositoryPort userRepositoryPort;
    private final CurrentUserPort currentUserPort;

    /**
     * Ensures the user has a valid access token, refreshing if necessary.
     */
    @Override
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
     */
    public String getCurrentUserId() {
        return currentUserPort.getCurrentUserId().value().value().toString();
    }
}
