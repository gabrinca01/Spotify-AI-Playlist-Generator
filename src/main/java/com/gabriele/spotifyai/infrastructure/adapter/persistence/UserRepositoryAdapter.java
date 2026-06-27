package com.gabriele.spotifyai.infrastructure.adapter.persistence;

import com.gabriele.spotifyai.application.port.out.UserRepositoryPort;
import com.gabriele.spotifyai.domain.user.User;
import com.gabriele.spotifyai.domain.user.UserId;
import com.gabriele.spotifyai.infrastructure.adapter.persistence.mapper.UserPersistenceMapper;
import com.gabriele.spotifyai.infrastructure.adapter.persistence.repository.UserJpaRepository;
import com.gabriele.spotifyai.shared.config.FullApplicationOnly;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Optional;
import java.util.UUID;

/**
 * Persistence adapter implementing {@link UserRepositoryPort}.
 */
@FullApplicationOnly
@Component
@RequiredArgsConstructor
public class UserRepositoryAdapter implements UserRepositoryPort {

    private final UserJpaRepository userJpaRepository;
    private final UserPersistenceMapper userPersistenceMapper;

    @Override
    public Optional<User> findById(UserId userId) {
        return userJpaRepository.findById(UUID.fromString(userId.value().value().toString()))
                .map(userPersistenceMapper::toDomain);
    }

    @Override
    public Optional<User> findBySpotifyUserId(String spotifyUserId) {
        return userJpaRepository.findBySpotifyUserId(spotifyUserId)
                .map(userPersistenceMapper::toDomain);
    }

    @Override
    public User save(User user) {
        // TODO: encrypt tokens before persistence
        var entity = userPersistenceMapper.toEntity(user);
        var saved = userJpaRepository.save(entity);
        return userPersistenceMapper.toDomain(saved);
    }
}
