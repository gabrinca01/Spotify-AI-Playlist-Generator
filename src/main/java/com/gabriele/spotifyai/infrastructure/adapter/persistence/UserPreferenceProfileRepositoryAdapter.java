package com.gabriele.spotifyai.infrastructure.adapter.persistence;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.gabriele.spotifyai.application.port.out.UserPreferenceProfileRepositoryPort;
import com.gabriele.spotifyai.domain.preference.StructuredPreferences;
import com.gabriele.spotifyai.domain.preference.UserPreferenceProfile;
import com.gabriele.spotifyai.domain.user.UserId;
import com.gabriele.spotifyai.infrastructure.adapter.persistence.mapper.PreferencePersistenceMapper;
import com.gabriele.spotifyai.infrastructure.adapter.persistence.repository.UserPreferenceProfileJpaRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Persistence adapter implementing {@link UserPreferenceProfileRepositoryPort} with an
 * atomic PostgreSQL upsert.
 */
@Component
@Profile("!test")
@RequiredArgsConstructor
public class UserPreferenceProfileRepositoryAdapter implements UserPreferenceProfileRepositoryPort {

    private static final ObjectMapper JSON = new ObjectMapper();

    private final UserPreferenceProfileJpaRepository jpaRepository;
    private final PreferencePersistenceMapper mapper;

    @Override
    public Optional<UserPreferenceProfile> findByUserId(UserId userId) {
        return jpaRepository.findById(mapper.toUuid(userId)).map(mapper::toDomain);
    }

    @Override
    public UserPreferenceProfile upsert(UserPreferenceProfile profile) {
        UUID userId = mapper.toUuid(profile.userId());
        StructuredPreferences preferences = profile.preferences();
        jpaRepository.upsert(
                userId,
                toJson(preferences.preferredGenres()),
                toJson(preferences.preferredDecades()),
                toJson(preferences.preferredMoods()),
                nameOrNull(preferences.energy()),
                nameOrNull(preferences.instrumental()),
                nameOrNull(preferences.explicitContent()),
                profile.updatedAt());
        return jpaRepository.findById(userId)
                .map(mapper::toDomain)
                .orElseThrow(() -> new IllegalStateException("Upserted preference profile not found"));
    }

    @Override
    public void deleteByUserId(UserId userId) {
        jpaRepository.deleteByUserId(mapper.toUuid(userId));
    }

    private static String toJson(List<?> values) {
        try {
            return JSON.writeValueAsString(values);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Could not serialize preference list", ex);
        }
    }

    private static String nameOrNull(Enum<?> value) {
        return value == null ? null : value.name();
    }
}
