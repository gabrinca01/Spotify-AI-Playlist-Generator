package com.gabriele.spotifyai.infrastructure.adapter.persistence;

import com.gabriele.spotifyai.application.port.out.PreferenceMemoryRepositoryPort;
import com.gabriele.spotifyai.domain.preference.ConfirmationStatus;
import com.gabriele.spotifyai.domain.preference.IndexingStatus;
import com.gabriele.spotifyai.domain.preference.PreferenceMemory;
import com.gabriele.spotifyai.domain.preference.PreferenceMemoryId;
import com.gabriele.spotifyai.domain.user.UserId;
import org.springframework.context.annotation.Primary;
import org.springframework.context.annotation.Profile;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * In-memory {@link PreferenceMemoryRepositoryPort} for the {@code test} profile.
 * Keeps insertion order so "oldest first" matches the PostgreSQL adapter.
 */
@Profile("test")
@Primary
@Component
public class InMemoryPreferenceMemoryRepositoryAdapter implements PreferenceMemoryRepositoryPort {

    private final List<PreferenceMemory> memories = new ArrayList<>();
    private final Map<PreferenceMemoryId, Integer> attempts = new HashMap<>();
    private final Map<PreferenceMemoryId, Instant> scheduledRetries = new HashMap<>();

    @Override
    public synchronized List<PreferenceMemory> insertAll(List<PreferenceMemory> newMemories) {
        for (PreferenceMemory memory : newMemories) {
            if (!isLive(memory)) {
                continue;
            }
            boolean duplicate = memories.stream().anyMatch(existing -> isLive(existing)
                    && existing.getUserId().equals(memory.getUserId())
                    && existing.comparisonKey().equals(memory.comparisonKey()));
            if (duplicate) {
                throw new DataIntegrityViolationException("A live preference with this text already exists");
            }
        }
        memories.addAll(newMemories);
        return List.copyOf(newMemories);
    }

    private static boolean isLive(PreferenceMemory memory) {
        return memory.getConfirmationStatus() == ConfirmationStatus.PENDING
                || memory.getConfirmationStatus() == ConfirmationStatus.CONFIRMED;
    }

    @Override
    public synchronized List<PreferenceMemory> findByUserIdAndStatus(UserId userId, ConfirmationStatus status) {
        return memories.stream()
                .filter(memory -> memory.getUserId().equals(userId))
                .filter(memory -> memory.getConfirmationStatus() == status)
                .toList();
    }

    @Override
    public synchronized long countByUserIdAndStatus(UserId userId, ConfirmationStatus status) {
        return findByUserIdAndStatus(userId, status).size();
    }

    @Override
    public synchronized int deleteAllByUserId(UserId userId) {
        int before = memories.size();
        memories.removeIf(memory -> memory.getUserId().equals(userId));
        return before - memories.size();
    }

    @Override
    public synchronized Optional<PreferenceMemory> findByIdAndUserId(PreferenceMemoryId id, UserId userId) {
        return memories.stream()
                .filter(memory -> memory.getId().equals(id) && memory.getUserId().equals(userId))
                .findFirst();
    }

    @Override
    public synchronized Optional<PreferenceMemory> findById(PreferenceMemoryId id) {
        return memories.stream()
                .filter(memory -> memory.getId().equals(id))
                .findFirst();
    }

    @Override
    public synchronized Optional<PreferenceMemory> claimForIndexing(PreferenceMemoryId id) {
        for (int i = 0; i < memories.size(); i++) {
            PreferenceMemory current = memories.get(i);
            if (current.getId().equals(id)
                    && current.getConfirmationStatus() == ConfirmationStatus.CONFIRMED
                    && current.getIndexingStatus() == IndexingStatus.PENDING) {
                PreferenceMemory claimed = current.claimForIndexing();
                memories.set(i, claimed);
                attempts.merge(id, 1, Integer::sum);
                return Optional.of(claimed);
            }
        }
        return Optional.empty();
    }

    @Override
    public synchronized boolean markIndexed(PreferenceMemoryId id) {
        return replaceProcessing(id, PreferenceMemory::markIndexed);
    }

    @Override
    public synchronized boolean markIndexingFailed(PreferenceMemoryId id, String errorCode, Instant nextRetryAt) {
        Objects.requireNonNull(errorCode, "errorCode");
        boolean updated = replaceProcessing(id, PreferenceMemory::markIndexingFailed);
        if (updated) {
            scheduledRetries.put(id, nextRetryAt);
        }
        return updated;
    }

    @Override
    public synchronized int indexingAttempts(PreferenceMemoryId id) {
        return attempts.getOrDefault(id, 0);
    }

    public synchronized Instant scheduledRetryAt(PreferenceMemoryId id) {
        return scheduledRetries.get(id);
    }

    @Override
    public synchronized boolean requeueForManualIndexing(PreferenceMemoryId id, UserId userId) {
        for (int i = 0; i < memories.size(); i++) {
            PreferenceMemory current = memories.get(i);
            if (current.getId().equals(id)
                    && current.getUserId().equals(userId)
                    && current.isConfirmed()
                    && (current.getIndexingStatus() == IndexingStatus.INDEXED
                    || current.getIndexingStatus() == IndexingStatus.FAILED)) {
                memories.set(i, current.requestReindex());
                attempts.put(id, 0);
                scheduledRetries.remove(id);
                return true;
            }
        }
        return false;
    }

    private boolean replaceProcessing(PreferenceMemoryId id, java.util.function.UnaryOperator<PreferenceMemory> transition) {
        for (int i = 0; i < memories.size(); i++) {
            PreferenceMemory current = memories.get(i);
            if (current.getId().equals(id) && current.getIndexingStatus() == IndexingStatus.PROCESSING) {
                memories.set(i, transition.apply(current));
                return true;
            }
        }
        return false;
    }

    @Override
    public synchronized boolean updateFromPending(PreferenceMemory updated) {
        for (int i = 0; i < memories.size(); i++) {
            PreferenceMemory current = memories.get(i);
            if (current.getId().equals(updated.getId())
                    && current.getUserId().equals(updated.getUserId())
                    && current.getConfirmationStatus() == ConfirmationStatus.PENDING) {
                memories.set(i, updated);
                return true;
            }
        }
        return false;
    }
}
