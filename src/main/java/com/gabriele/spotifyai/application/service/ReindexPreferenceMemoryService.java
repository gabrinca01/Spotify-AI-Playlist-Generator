package com.gabriele.spotifyai.application.service;

import com.gabriele.spotifyai.application.port.in.ReindexPreferenceMemoryUseCase;
import com.gabriele.spotifyai.application.port.out.CurrentUserPort;
import com.gabriele.spotifyai.application.port.out.PreferenceIndexingAvailabilityPort;
import com.gabriele.spotifyai.application.port.out.PreferenceMemoryRepositoryPort;
import com.gabriele.spotifyai.domain.preference.IndexingStatus;
import com.gabriele.spotifyai.domain.preference.PreferenceMemory;
import com.gabriele.spotifyai.domain.preference.PreferenceMemoryId;
import com.gabriele.spotifyai.domain.user.UserId;
import com.gabriele.spotifyai.shared.exception.ConflictException;
import com.gabriele.spotifyai.shared.exception.IndexingUnavailableException;
import com.gabriele.spotifyai.shared.exception.ResourceNotFoundException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * Queues one confirmed preference for the background indexer.
 *
 * <p>The worker discovers the pending row later. This service does not call the
 * embedding provider or the vector store. Logs contain the user id and memory id only.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ReindexPreferenceMemoryService implements ReindexPreferenceMemoryUseCase {

    private static final String MEMORY = "Preference memory";

    private final CurrentUserPort currentUserPort;
    private final PreferenceMemoryRepositoryPort memoryRepository;
    private final PreferenceIndexingAvailabilityPort indexingAvailability;

    @Override
    public void request(PreferenceMemoryId id) {
        UserId userId = currentUserPort.getCurrentUserId();
        PreferenceMemory memory = requireOwned(id, userId);
        if (!indexingAvailability.canQueueReindex()) {
            throw new IndexingUnavailableException();
        }
        if (!memory.isConfirmed()) {
            throw new ConflictException("Only a confirmed preference can be reindexed");
        }
        if (memory.getIndexingStatus() == IndexingStatus.PENDING) {
            return;
        }
        if (memory.getIndexingStatus() == IndexingStatus.PROCESSING) {
            throw new ConflictException("Preference indexing is already in progress");
        }
        if (memoryRepository.requeueForManualIndexing(id, userId)) {
            log.info("Preference reindex queued: userId={} memoryId={}", userId.value(), id.value());
            return;
        }
        resolveLostRace(id, userId);
    }

    private void resolveLostRace(PreferenceMemoryId id, UserId userId) {
        PreferenceMemory current = requireOwned(id, userId);
        if (!current.isConfirmed()) {
            throw new ConflictException("Only a confirmed preference can be reindexed");
        }
        if (current.getIndexingStatus() == IndexingStatus.PENDING) {
            return;
        }
        if (current.getIndexingStatus() == IndexingStatus.PROCESSING) {
            throw new ConflictException("Preference indexing is already in progress");
        }
        throw new ConflictException("Preference indexing state changed");
    }

    private PreferenceMemory requireOwned(PreferenceMemoryId id, UserId userId) {
        return memoryRepository.findByIdAndUserId(id, userId)
                .orElseThrow(() -> new ResourceNotFoundException(MEMORY, id.value().toString()));
    }
}
