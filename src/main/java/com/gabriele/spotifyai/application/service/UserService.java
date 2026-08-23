package com.gabriele.spotifyai.application.service;

import com.gabriele.spotifyai.application.port.out.OAuthSessionPort;
import com.gabriele.spotifyai.application.port.out.UserRepositoryPort;
import com.gabriele.spotifyai.domain.user.OAuthToken;
import com.gabriele.spotifyai.domain.user.SpotifyProfile;
import com.gabriele.spotifyai.domain.user.User;
import com.gabriele.spotifyai.domain.user.UserRegistrationOutcome;
import com.gabriele.spotifyai.shared.exception.DuplicateSpotifyUserException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;

/**
 * Application service for user registration and profile synchronization.
 *
 * <p>Encapsulates user upsert rules after Spotify OAuth login. Does not access
 * HTTP sessions or databases directly — delegates to ports.
 */
@Slf4j
@Profile("!test")
@Service
@RequiredArgsConstructor
public class UserService {

    private final UserRepositoryPort userRepositoryPort;

    /**
     * Creates a new local user or updates an existing one from Spotify data.
     *
     * @param profile Spotify profile snapshot
     * @param token   OAuth credentials to associate with the user
     * @return registration outcome including whether the user was newly created
     */
    public UserRegistrationOutcome registerOrUpdate(SpotifyProfile profile, OAuthToken token) {
        return userRepositoryPort.findBySpotifyUserId(profile.spotifyUserId())
                .map(existing -> updateExistingUser(existing, profile, token))
                .orElseGet(() -> createNewUser(profile, token));
    }

    private UserRegistrationOutcome createNewUser(SpotifyProfile profile, OAuthToken token) {
        User user = User.createNew(profile, token);
        try {
            User saved = userRepositoryPort.save(user);
            log.info("User created: userId={} spotifyUserId={}", saved.getId().value().value(), saved.getSpotifyUserId());
            return new UserRegistrationOutcome(saved, true);
        } catch (DataIntegrityViolationException ex) {
            log.warn("Concurrent registration detected for spotifyUserId={}", profile.spotifyUserId());
            return userRepositoryPort.findBySpotifyUserId(profile.spotifyUserId())
                    .map(existing -> updateExistingUser(existing, profile, token))
                    .orElseThrow(() -> new DuplicateSpotifyUserException(profile.spotifyUserId()));
        }
    }

    private UserRegistrationOutcome updateExistingUser(User existing, SpotifyProfile profile, OAuthToken token) {
        existing.syncFromSpotifyProfile(profile);
        existing.updateToken(token);
        User saved = userRepositoryPort.save(existing);
        log.info("User updated: userId={} spotifyUserId={}", saved.getId().value().value(), saved.getSpotifyUserId());
        return new UserRegistrationOutcome(saved, false);
    }
}
