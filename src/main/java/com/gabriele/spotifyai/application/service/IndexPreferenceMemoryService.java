package com.gabriele.spotifyai.application.service;

import com.gabriele.spotifyai.application.dto.result.PreferenceIndexingOutcome;
import com.gabriele.spotifyai.application.port.in.IndexPreferenceMemoryUseCase;
import com.gabriele.spotifyai.application.port.out.PreferenceEmbeddingPort;
import com.gabriele.spotifyai.application.port.out.PreferenceMemoryIndexPort;
import com.gabriele.spotifyai.application.port.out.PreferenceMemoryRepositoryPort;
import com.gabriele.spotifyai.application.preference.EmbeddingVector;
import com.gabriele.spotifyai.application.preference.IndexingRetryPolicy;
import com.gabriele.spotifyai.application.preference.PreferenceContentHasher;
import com.gabriele.spotifyai.domain.preference.IndexingStatus;
import com.gabriele.spotifyai.domain.preference.PreferenceMemory;
import com.gabriele.spotifyai.domain.preference.PreferenceMemoryId;
import com.gabriele.spotifyai.shared.exception.PreferenceEmbeddingException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
import java.util.Objects;

/**
 * Connects embedding generation to vector persistence for one memory.
 *
 * <p>No {@code @Transactional} on this class. The repository claims the row and later
 * records the outcome in their own short transactions. The embedding call sits between
 * those transactions, so a provider request never holds a database connection.
 *
 * <p>The bean exists only when indexing is enabled. Tests construct it directly.
 */
@Slf4j
@Service
@Profile("!test")
@ConditionalOnProperty(prefix = "app.preferences.indexing", name = "enabled", havingValue = "true")
@RequiredArgsConstructor
public class IndexPreferenceMemoryService implements IndexPreferenceMemoryUseCase {

    private static final String INDEX_WRITE_FAILED = "INDEX_WRITE_FAILED";
    private static final String INDEXING_FAILED = "INDEXING_FAILED";

    private final PreferenceMemoryRepositoryPort memoryRepository;
    private final PreferenceEmbeddingPort embeddingPort;
    private final PreferenceMemoryIndexPort indexPort;
    private final IndexingRetryPolicy retryPolicy;
    private final Clock clock;

    @Override
    public PreferenceIndexingOutcome index(PreferenceMemoryId memoryId) {
        Objects.requireNonNull(memoryId, "memoryId");
        PreferenceMemory claimed = memoryRepository.claimForIndexing(memoryId).orElse(null);
        if (claimed == null) {
            return outcomeWhenNotClaimed(memoryId);
        }
        try {
            EmbeddingVector vector = embeddingPort.embed(claimed.getContent());
            Objects.requireNonNull(vector, "vector");
            String contentHash = PreferenceContentHasher.sha256Hex(claimed.getContent());
            indexPort.upsert(claimed.getId(), claimed.getUserId(), vector, contentHash);
            if (!memoryRepository.markIndexed(claimed.getId())) {
                throw new IllegalStateException("Claimed preference memory was not marked indexed");
            }
            log.info("Preference memory indexed: memoryId={}", claimed.getId().value());
            return PreferenceIndexingOutcome.INDEXED;
        } catch (RuntimeException ex) {
            recordFailure(claimed.getId(), ex);
            throw ex;
        }
    }

    private PreferenceIndexingOutcome outcomeWhenNotClaimed(PreferenceMemoryId memoryId) {
        return memoryRepository.findById(memoryId)
                .map(IndexPreferenceMemoryService::outcomeFor)
                .orElse(PreferenceIndexingOutcome.NOT_FOUND);
    }

    private static PreferenceIndexingOutcome outcomeFor(PreferenceMemory memory) {
        if (memory.getIndexingStatus() == IndexingStatus.INDEXED) {
            return PreferenceIndexingOutcome.ALREADY_INDEXED;
        }
        if (memory.getIndexingStatus() == IndexingStatus.PROCESSING
                || memory.getIndexingStatus() == IndexingStatus.PENDING) {
            return PreferenceIndexingOutcome.ALREADY_PROCESSING;
        }
        return PreferenceIndexingOutcome.NOT_ELIGIBLE;
    }

    private void recordFailure(PreferenceMemoryId memoryId, RuntimeException failure) {
        String errorCode = errorCode(failure);
        try {
            int attempts = memoryRepository.indexingAttempts(memoryId);
            Instant retryAt = retryPolicy.nextRetryAt(attempts, clock.instant()).orElse(null);
            memoryRepository.markIndexingFailed(memoryId, errorCode, retryAt);
        } catch (RuntimeException markFailed) {
            failure.addSuppressed(markFailed);
        }
        log.warn("Preference indexing failed: memoryId={} errorCode={}", memoryId.value(), errorCode);
    }

    private static String errorCode(RuntimeException failure) {
        if (failure instanceof PreferenceEmbeddingException embeddingFailure) {
            return embeddingFailure.getErrorCode();
        }
        if (failure instanceof DataIntegrityViolationException) {
            return INDEX_WRITE_FAILED;
        }
        return INDEXING_FAILED;
    }
}
