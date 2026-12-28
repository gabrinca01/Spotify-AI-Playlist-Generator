package com.gabriele.spotifyai.infrastructure.adapter.persistence.mapper;

import com.gabriele.spotifyai.domain.preference.ConfirmationStatus;
import com.gabriele.spotifyai.domain.preference.EnergyLevel;
import com.gabriele.spotifyai.domain.preference.IndexingStatus;
import com.gabriele.spotifyai.domain.preference.ExplicitContentPreference;
import com.gabriele.spotifyai.domain.preference.InstrumentalPreference;
import com.gabriele.spotifyai.domain.preference.PreferenceMemory;
import com.gabriele.spotifyai.domain.preference.PreferenceMemoryId;
import com.gabriele.spotifyai.domain.preference.PreferenceOrigin;
import com.gabriele.spotifyai.domain.preference.StructuredPreferences;
import com.gabriele.spotifyai.domain.preference.UserPreferenceProfile;
import com.gabriele.spotifyai.domain.shared.DomainId;
import com.gabriele.spotifyai.domain.user.UserId;
import com.gabriele.spotifyai.infrastructure.adapter.persistence.entity.PreferenceMemoryEntity;
import com.gabriele.spotifyai.infrastructure.adapter.persistence.entity.UserPreferenceProfileEntity;
import org.springframework.stereotype.Component;

import java.util.UUID;

/**
 * Maps preference domain objects to and from JPA entities.
 *
 * <p>Hand-written rather than MapStruct: {@link PreferenceMemory} is only constructible
 * through its factories, and enums are stored as plain strings.
 */
@Component
public class PreferencePersistenceMapper {

    public UserPreferenceProfile toDomain(UserPreferenceProfileEntity entity) {
        StructuredPreferences preferences = new StructuredPreferences(
                entity.getPreferredGenres(),
                entity.getPreferredDecades(),
                entity.getPreferredMoods(),
                enumOrNull(EnergyLevel.class, entity.getEnergy()),
                enumOrNull(InstrumentalPreference.class, entity.getInstrumental()),
                enumOrNull(ExplicitContentPreference.class, entity.getExplicitContent()));
        return new UserPreferenceProfile(
                toUserId(entity.getUserId()), preferences, entity.getCreatedAt(), entity.getUpdatedAt());
    }

    public PreferenceMemoryEntity toNewEntity(PreferenceMemory memory) {
        return PreferenceMemoryEntity.builder()
                .id(memory.getId().value().value())
                .userId(toUuid(memory.getUserId()))
                .content(memory.getContent())
                .origin(memory.getOrigin().name())
                .confirmationStatus(memory.getConfirmationStatus().name())
                .indexingStatus(memory.getIndexingStatus().name())
                .indexingAttempts(0)
                .createdAt(memory.getCreatedAt())
                .updatedAt(memory.getUpdatedAt())
                .confirmedAt(memory.getConfirmedAt())
                .newEntity(true)
                .build();
    }

    public PreferenceMemory toDomain(PreferenceMemoryEntity entity) {
        return PreferenceMemory.restore(
                new PreferenceMemoryId(new DomainId(entity.getId())),
                toUserId(entity.getUserId()),
                entity.getContent(),
                PreferenceOrigin.valueOf(entity.getOrigin()),
                ConfirmationStatus.valueOf(entity.getConfirmationStatus()),
                IndexingStatus.valueOf(entity.getIndexingStatus()),
                entity.getCreatedAt(),
                entity.getUpdatedAt(),
                entity.getConfirmedAt());
    }

    public UUID toUuid(UserId userId) {
        return userId.value().value();
    }

    private static UserId toUserId(UUID uuid) {
        return new UserId(new DomainId(uuid));
    }

    private static <E extends Enum<E>> E enumOrNull(Class<E> type, String value) {
        return value == null ? null : Enum.valueOf(type, value);
    }
}
