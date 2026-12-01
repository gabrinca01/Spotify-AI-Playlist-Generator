package com.gabriele.spotifyai.infrastructure.adapter.persistence;

import com.gabriele.spotifyai.application.port.out.PreferenceMemoryRepositoryPort;
import com.gabriele.spotifyai.domain.preference.ConfirmationStatus;
import com.gabriele.spotifyai.domain.preference.PreferenceMemory;
import com.gabriele.spotifyai.domain.preference.PreferenceMemoryId;
import com.gabriele.spotifyai.domain.user.UserId;
import org.springframework.context.annotation.Primary;
import org.springframework.context.annotation.Profile;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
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
