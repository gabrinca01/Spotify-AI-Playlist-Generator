package com.gabriele.spotifyai.infrastructure.adapter.persistence;

import com.gabriele.spotifyai.application.port.out.PreferenceIndexingQueuePort;
import com.gabriele.spotifyai.application.preference.StaleIndexingClaim;
import com.gabriele.spotifyai.domain.preference.PreferenceMemoryId;
import com.gabriele.spotifyai.domain.shared.DomainId;
import com.gabriele.spotifyai.infrastructure.adapter.persistence.repository.PreferenceMemoryJpaRepository;
import org.springframework.context.annotation.Profile;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Reads indexing candidates from {@code preference_memories}. The partial index
 * {@code idx_pref_mem_indexing_claim} covers pending discovery and due retries.
 * Requeue and recovery each run in their own short transaction.
 */
@Component
@Profile("!test")
public class PreferenceIndexingQueueAdapter implements PreferenceIndexingQueuePort {

    private final PreferenceMemoryJpaRepository jpaRepository;

    public PreferenceIndexingQueueAdapter(PreferenceMemoryJpaRepository jpaRepository) {
        this.jpaRepository = jpaRepository;
    }

    @Override
    public List<PreferenceMemoryId> findPending(int limit) {
        return jpaRepository.findPendingIndexingIds(page(limit)).stream()
                .map(PreferenceIndexingQueueAdapter::memoryId)
                .toList();
    }

    @Override
    public List<PreferenceMemoryId> findDueRetries(int limit, int maxAttempts, Instant now) {
        return jpaRepository.findDueRetryIds(now, maxAttempts, page(limit)).stream()
                .map(PreferenceIndexingQueueAdapter::memoryId)
                .toList();
    }

    @Override
    public List<StaleIndexingClaim> findStaleProcessing(int limit, Instant staleBefore) {
        return jpaRepository.findStaleProcessing(staleBefore, page(limit)).stream()
                .map(row -> new StaleIndexingClaim(memoryId((UUID) row[0]), ((Number) row[1]).intValue()))
                .toList();
    }

    @Override
    @Transactional
    public boolean requeue(PreferenceMemoryId id, int maxAttempts, Instant now) {
        return jpaRepository.requeueForRetry(id.value().value(), maxAttempts, now) == 1;
    }

    @Override
    @Transactional
    public boolean recoverStale(PreferenceMemoryId id, Instant staleBefore, int attempts, Instant now,
                                Instant nextRetryAt, String errorCode) {
        String code = errorCode == null ? "" : errorCode;
        if (code.length() > 64) {
            code = code.substring(0, 64);
        }
        return jpaRepository.recoverStaleProcessing(
                id.value().value(), staleBefore, attempts, now, nextRetryAt, code) == 1;
    }

    private static PageRequest page(int limit) {
        return PageRequest.of(0, Math.max(limit, 1));
    }

    private static PreferenceMemoryId memoryId(UUID id) {
        return new PreferenceMemoryId(new DomainId(id));
    }
}
