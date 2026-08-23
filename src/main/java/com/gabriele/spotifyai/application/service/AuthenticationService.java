package com.gabriele.spotifyai.application.service;

import com.gabriele.spotifyai.application.port.in.ProcessOAuthLoginUseCase;
import com.gabriele.spotifyai.application.port.out.EventPublisherPort;
import com.gabriele.spotifyai.application.port.out.SpotifyProfilePort;
import com.gabriele.spotifyai.domain.event.UserAuthenticatedEvent;
import com.gabriele.spotifyai.domain.user.AuthenticatedUser;
import com.gabriele.spotifyai.domain.user.OAuthToken;
import com.gabriele.spotifyai.domain.user.SpotifyProfile;
import com.gabriele.spotifyai.domain.user.UserRegistrationOutcome;
import com.gabriele.spotifyai.shared.exception.AuthenticationFailedException;
import com.gabriele.spotifyai.shared.exception.SpotifyIntegrationException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.RestClientResponseException;

/**
 * Application service orchestrating production Spotify OAuth login.
 *
 * <p>Transactional boundary: user profile upsert and credential persistence succeed or fail
 * together. Spotify profile retrieval occurs before the transaction opens network I/O to
 * Spotify; persistence is transactional via {@link UserRepositoryPort}.
 */
@Slf4j
@Profile("!test")
@Service
@RequiredArgsConstructor
public class AuthenticationService implements ProcessOAuthLoginUseCase {

    private final OAuthService oauthService;
    private final SpotifyProfilePort spotifyProfilePort;
    private final UserService userService;
    private final EventPublisherPort eventPublisherPort;

    @Override
    @Transactional
    public AuthenticatedUser completeLogin() {
        log.info("Authentication started");
        try {
            OAuthToken token = oauthService.currentSessionToken();
            SpotifyProfile profile = fetchSpotifyProfile();
            UserRegistrationOutcome outcome = userService.registerOrUpdate(profile, token);
            publishAuthenticationEvent(outcome);
            log.info("Authentication succeeded: userId={} spotifyUserId={} newUser={}",
                    outcome.user().getId().value().value(),
                    outcome.user().getSpotifyUserId(),
                    outcome.newlyCreated());
            return AuthenticatedUser.from(outcome.user());
        } catch (AuthenticationFailedException | SpotifyIntegrationException ex) {
            log.warn("Authentication failed: {}", ex.getMessage());
            throw ex;
        } catch (RuntimeException ex) {
            log.error("Authentication failed unexpectedly");
            throw new AuthenticationFailedException("Authentication could not be completed", ex);
        }
    }

    private SpotifyProfile fetchSpotifyProfile() {
        try {
            return spotifyProfilePort.fetchCurrentUserProfile();
        } catch (RestClientResponseException ex) {
            throw new AuthenticationFailedException("Spotify profile retrieval failed", ex);
        }
    }

    private void publishAuthenticationEvent(UserRegistrationOutcome outcome) {
        eventPublisherPort.publish(UserAuthenticatedEvent.of(
                outcome.user().getId().value().value().toString(),
                outcome.user().getSpotifyUserId(),
                outcome.newlyCreated()));
        // TODO: record audit entry when audit strategy is finalized
    }
}
