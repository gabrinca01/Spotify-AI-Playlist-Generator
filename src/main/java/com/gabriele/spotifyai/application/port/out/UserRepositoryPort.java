package com.gabriele.spotifyai.application.port.out;

import com.gabriele.spotifyai.domain.user.User;
import com.gabriele.spotifyai.domain.user.UserId;

import java.util.Optional;

/**
 * Outbound port for user persistence.
 */
public interface UserRepositoryPort {

    /**
     * Finds a user by internal ID.
     *
     * @param userId the user ID
     * @return optional user
     */
    Optional<User> findById(UserId userId);

    /**
     * Finds a user by Spotify user ID.
     *
     * @param spotifyUserId the Spotify user ID
     * @return optional user
     */
    Optional<User> findBySpotifyUserId(String spotifyUserId);

    /**
     * Persists a user aggregate.
     *
     * @param user the user to save
     * @return the saved user
     */
    User save(User user);
}
