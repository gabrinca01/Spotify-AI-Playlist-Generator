package com.gabriele.spotifyai.infrastructure.adapter.persistence;

import com.gabriele.spotifyai.application.port.out.TokenEncryptionPort;
import com.gabriele.spotifyai.application.port.out.UserRepositoryPort;
import com.gabriele.spotifyai.domain.user.User;
import com.gabriele.spotifyai.domain.user.UserId;
import com.gabriele.spotifyai.infrastructure.adapter.persistence.entity.UserEntity;
import com.gabriele.spotifyai.infrastructure.adapter.persistence.mapper.UserPersistenceMapper;
import com.gabriele.spotifyai.infrastructure.adapter.persistence.repository.UserJpaRepository;
import com.gabriele.spotifyai.shared.exception.CredentialPersistenceException;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.util.Optional;
import java.util.UUID;

/**
 * Persistence adapter implementing {@link UserRepositoryPort}.
 *
 * <p>OAuth tokens are encrypted via {@link TokenEncryptionPort} before persistence
 * and decrypted when mapped back to the domain model.
 */
@Component
@Profile("!test")
@RequiredArgsConstructor
public class UserRepositoryAdapter implements UserRepositoryPort {

    private final UserJpaRepository userJpaRepository;
    private final UserPersistenceMapper userPersistenceMapper;
    private final TokenEncryptionPort tokenEncryptionPort;

    @Override
    public Optional<User> findById(UserId userId) {
        return userJpaRepository.findById(UUID.fromString(userId.value().value().toString()))
                .map(this::toDomainDecrypted);
    }

    @Override
    public Optional<User> findBySpotifyUserId(String spotifyUserId) {
        return userJpaRepository.findBySpotifyUserId(spotifyUserId)
                .map(this::toDomainDecrypted);
    }

    @Override
    public User save(User user) {
        try {
            UserEntity entity = userPersistenceMapper.toEntity(user);
            encryptTokenFields(entity);
            UserEntity saved = userJpaRepository.save(entity);
            return toDomainDecrypted(saved);
        } catch (RuntimeException ex) {
            throw new CredentialPersistenceException("Failed to persist user", ex);
        }
    }

    private User toDomainDecrypted(UserEntity entity) {
        UserEntity decrypted = UserEntity.builder()
                .id(entity.getId())
                .spotifyUserId(entity.getSpotifyUserId())
                .displayName(entity.getDisplayName())
                .email(entity.getEmail())
                .country(entity.getCountry())
                .profileImageUrl(entity.getProfileImageUrl())
                .accessToken(tokenEncryptionPort.decrypt(entity.getAccessToken()))
                .refreshToken(entity.getRefreshToken() != null
                        ? tokenEncryptionPort.decrypt(entity.getRefreshToken())
                        : null)
                .tokenExpiresAt(entity.getTokenExpiresAt())
                .tokenType(entity.getTokenType())
                .createdAt(entity.getCreatedAt())
                .updatedAt(entity.getUpdatedAt())
                .build();
        return userPersistenceMapper.toDomain(decrypted);
    }

    private void encryptTokenFields(UserEntity entity) {
        entity.setAccessToken(tokenEncryptionPort.encrypt(entity.getAccessToken()));
        if (entity.getRefreshToken() != null) {
            entity.setRefreshToken(tokenEncryptionPort.encrypt(entity.getRefreshToken()));
        }
    }
}
