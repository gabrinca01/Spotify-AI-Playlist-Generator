package com.gabriele.spotifyai.infrastructure.adapter.persistence;

import com.gabriele.spotifyai.application.port.out.PreferenceMemoryRepositoryPort;
import com.gabriele.spotifyai.domain.preference.ConfirmationStatus;
import com.gabriele.spotifyai.domain.preference.PreferenceMemory;
import com.gabriele.spotifyai.domain.preference.PreferenceMemoryId;
import com.gabriele.spotifyai.domain.user.UserId;
import com.gabriele.spotifyai.infrastructure.adapter.persistence.mapper.PreferencePersistenceMapper;
import com.gabriele.spotifyai.infrastructure.adapter.persistence.repository.PreferenceMemoryJpaRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * Persistence adapter implementing {@link PreferenceMemoryRepositoryPort}.
 */
@Component
@Profile("!test")
@RequiredArgsConstructor
public class PreferenceMemoryRepositoryAdapter implements PreferenceMemoryRepositoryPort {

    private final PreferenceMemoryJpaRepository jpaRepository;
    private final PreferencePersistenceMapper mapper;

    @Override
    public List<PreferenceMemory> insertAll(List<PreferenceMemory> memories) {
        List<PreferenceMemory> stored = jpaRepository.saveAll(memories.stream().map(mapper::toNewEntity).toList()).stream()
                .map(mapper::toDomain)
                .toList();
        // Flush so a duplicate live-text conflict fails this call, not a later commit.
        jpaRepository.flush();
        return stored;
    }

    @Override
    public List<PreferenceMemory> findByUserIdAndStatus(UserId userId, ConfirmationStatus status) {
        return jpaRepository.findByUserIdAndConfirmationStatusOrderByCreatedAtAsc(mapper.toUuid(userId), status.name())
                .stream()
                .map(mapper::toDomain)
                .toList();
    }

    @Override
    public long countByUserIdAndStatus(UserId userId, ConfirmationStatus status) {
        return jpaRepository.countByUserIdAndConfirmationStatus(mapper.toUuid(userId), status.name());
    }

    @Override
    public int deleteAllByUserId(UserId userId) {
        return jpaRepository.deleteAllByUserId(mapper.toUuid(userId));
    }

    @Override
    public Optional<PreferenceMemory> findByIdAndUserId(PreferenceMemoryId id, UserId userId) {
        return jpaRepository.findByIdAndUserId(id.value().value(), mapper.toUuid(userId))
                .map(mapper::toDomain);
    }

    @Override
    public Optional<PreferenceMemory> findById(PreferenceMemoryId id) {
        return jpaRepository.findById(id.value().value()).map(mapper::toDomain);
    }

    @Override
    @Transactional
    public Optional<PreferenceMemory> claimForIndexing(PreferenceMemoryId id) {
        Instant now = Instant.now();
        int updated = jpaRepository.claimForIndexing(id.value().value(), now);
        if (updated != 1) {
            return Optional.empty();
        }
        return Optional.of(jpaRepository.findById(id.value().value())
                .map(mapper::toDomain)
                .orElseThrow(() -> new IllegalStateException("Claimed preference memory could not be reloaded")));
    }

    @Override
    @Transactional
    public boolean markIndexed(PreferenceMemoryId id) {
        return jpaRepository.markIndexed(id.value().value(), Instant.now()) == 1;
    }

    @Override
    @Transactional
    public boolean markIndexingFailed(PreferenceMemoryId id, String errorCode, Instant nextRetryAt) {
        String code = errorCode == null ? "" : errorCode;
        if (code.length() > 64) {
            code = code.substring(0, 64);
        }
        return jpaRepository.markIndexingFailed(id.value().value(), code, nextRetryAt, Instant.now()) == 1;
    }

    @Override
    public int indexingAttempts(PreferenceMemoryId id) {
        Integer attempts = jpaRepository.findIndexingAttempts(id.value().value());
        return attempts == null ? 0 : attempts;
    }

    @Override
    @Transactional
    public boolean requeueForManualIndexing(PreferenceMemoryId id, UserId userId) {
        return jpaRepository.requeueForManualIndexing(
                id.value().value(), mapper.toUuid(userId), Instant.now()) == 1;
    }

    @Override
    public boolean updateFromPending(PreferenceMemory memory) {
        int updated = jpaRepository.updateFromPending(
                memory.getId().value().value(),
                mapper.toUuid(memory.getUserId()),
                memory.getConfirmationStatus().name(),
                memory.getIndexingStatus().name(),
                memory.getUpdatedAt(),
                memory.getConfirmedAt());
        return updated == 1;
    }
}
