package com.gabriele.spotifyai.application.service;

import com.gabriele.spotifyai.application.port.out.UserRepositoryPort;
import com.gabriele.spotifyai.domain.user.OAuthToken;
import com.gabriele.spotifyai.domain.user.User;
import com.gabriele.spotifyai.shared.exception.CredentialPersistenceException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;

/**
 * Application service for associating OAuth credentials with users.
 *
 * <p>Token encryption at rest is handled by {@link UserRepositoryPort} infrastructure
 * adapters; this service validates persistence outcomes at the application boundary.
 */
@Slf4j
@Profile("!test")
@Service
@RequiredArgsConstructor
public class CredentialService {

    private final UserRepositoryPort userRepositoryPort;

    /**
     * Persists OAuth credentials on the given user aggregate.
     *
     * @param user  the user aggregate with updated token
     * @param token the OAuth credentials to persist
     * @return the saved user
     */
    public User persistCredentials(User user, OAuthToken token) {
        try {
            user.updateToken(token);
            User saved = userRepositoryPort.save(user);
            log.debug("OAuth credentials persisted for userId={}", saved.getId().value().value());
            return saved;
        } catch (RuntimeException ex) {
            log.error("Credential persistence failed for spotifyUserId={}", user.getSpotifyUserId());
            throw new CredentialPersistenceException("Failed to persist OAuth credentials", ex);
        }
    }
}
