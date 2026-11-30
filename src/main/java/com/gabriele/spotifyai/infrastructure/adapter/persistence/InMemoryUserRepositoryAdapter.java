package com.gabriele.spotifyai.infrastructure.adapter.persistence;

import com.gabriele.spotifyai.application.port.out.UserRepositoryPort;
import com.gabriele.spotifyai.domain.user.User;
import com.gabriele.spotifyai.domain.user.UserId;
import org.springframework.context.annotation.Primary;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * In-memory {@link UserRepositoryPort} for the {@code test} profile.
 *
 * <p>Allows Spring context and OAuth security tests to start without PostgreSQL
 * while production uses {@link UserRepositoryAdapter}.
 */
@Profile("test")
@Primary
@Component
public class InMemoryUserRepositoryAdapter implements UserRepositoryPort {

    private final Map<String, User> byId = new ConcurrentHashMap<>();
    private final Map<String, User> bySpotifyId = new ConcurrentHashMap<>();

    @Override
    public Optional<User> findById(UserId userId) {
        if (userId == null || userId.value() == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(byId.get(userId.value().value().toString()));
    }

    @Override
    public Optional<User> findBySpotifyUserId(String spotifyUserId) {
        if (spotifyUserId == null || spotifyUserId.isBlank()) {
            return Optional.empty();
        }
        return Optional.ofNullable(bySpotifyId.get(spotifyUserId));
    }

    @Override
    public User save(User user) {
        String id = user.getId().value().value().toString();
        byId.put(id, user);
        if (user.getSpotifyUserId() != null) {
            bySpotifyId.put(user.getSpotifyUserId(), user);
        }
        return user;
    }
}
