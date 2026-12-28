package com.gabriele.spotifyai.application.service;

import com.gabriele.spotifyai.application.dto.result.PreferenceIndexingOutcome;
import com.gabriele.spotifyai.application.port.in.IndexPreferenceMemoryUseCase;
import com.gabriele.spotifyai.application.port.out.PreferenceIndexingMetricsPort;
import com.gabriele.spotifyai.application.port.out.PreferenceIndexingQueuePort;
import com.gabriele.spotifyai.application.preference.IndexingRetryPolicy;
import com.gabriele.spotifyai.application.preference.StaleIndexingClaim;
import com.gabriele.spotifyai.domain.preference.PreferenceMemoryId;
import com.gabriele.spotifyai.shared.exception.PreferenceEmbeddingException;
import lombok.extern.slf4j.Slf4j;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

/**
 * Polls for preference memories that can be indexed and hands each id to
 * {@link IndexPreferenceMemoryUseCase}. Embedding and vector storage stay in that
 * use case. This class opens no database transaction.
 */
@Slf4j
public class PreferenceMemoryIndexingWorker {

    static final String PROCESSING_TIMEOUT = "PROCESSING_TIMEOUT";

    private final PreferenceIndexingQueuePort queue;
    private final IndexPreferenceMemoryUseCase indexing;
    private final IndexingRetryPolicy retryPolicy;
    private final Clock clock;
    private final PreferenceIndexingMetricsPort metrics;
    private final boolean enabled;
    private final int batchSize;
    private final Duration processingLease;

    public PreferenceMemoryIndexingWorker(
            PreferenceIndexingQueuePort queue,
            IndexPreferenceMemoryUseCase indexing,
            IndexingRetryPolicy retryPolicy,
            Clock clock,
            PreferenceIndexingMetricsPort metrics,
            boolean enabled,
            int batchSize,
            Duration processingLease) {
        if (batchSize < 1) {
            throw new IllegalArgumentException("batchSize must be at least 1");
        }
        if (processingLease == null || processingLease.isZero() || processingLease.isNegative()) {
            throw new IllegalArgumentException("processingLease must be positive");
        }
        this.queue = queue;
        this.indexing = indexing;
        this.retryPolicy = retryPolicy;
        this.clock = clock;
        this.metrics = metrics;
        this.enabled = enabled;
        this.batchSize = batchSize;
        this.processingLease = processingLease;
    }

    /**
     * One poll: recover abandoned claims, requeue due failures, then index a batch of
     * pending ids. A failure on one memory does not stop the others.
     */
    public void poll() {
        if (!enabled) {
            return;
        }
        Instant now = clock.instant();
        recoverAbandoned(now);
        requeueDue(now);
        List<PreferenceMemoryId> pending = queue.findPending(batchSize);
        int processed = 0;
        for (PreferenceMemoryId id : pending) {
            if (processed == batchSize) {
                break;
            }
            processed++;
            indexOne(id);
        }
    }

    private void recoverAbandoned(Instant now) {
        Instant staleBefore = now.minus(processingLease);
        for (StaleIndexingClaim claim : queue.findStaleProcessing(batchSize, staleBefore)) {
            Instant retryAt = retryPolicy.nextRetryAt(claim.attempts(), now).orElse(null);
            boolean recovered = queue.recoverStale(
                    claim.id(), staleBefore, claim.attempts(), now, retryAt, PROCESSING_TIMEOUT);
            if (recovered) {
                metrics.recordRecovered();
                log.warn("Recovered an abandoned preference indexing claim: memoryId={} errorCode={}",
                        claim.id().value(), PROCESSING_TIMEOUT);
            }
        }
    }

    private void requeueDue(Instant now) {
        for (PreferenceMemoryId id : queue.findDueRetries(batchSize, retryPolicy.maxAttempts(), now)) {
            if (queue.requeue(id, retryPolicy.maxAttempts(), now)) {
                metrics.recordRequeued();
            }
        }
    }

    private void indexOne(PreferenceMemoryId id) {
        try {
            PreferenceIndexingOutcome outcome = indexing.index(id);
            if (outcome == PreferenceIndexingOutcome.INDEXED) {
                metrics.recordIndexed();
            } else {
                metrics.recordSkipped();
            }
        } catch (RuntimeException ex) {
            metrics.recordFailure();
            log.warn("Preference indexing worker continued after a failure: memoryId={} errorCode={}",
                    id.value(), errorCode(ex));
        }
    }

    private static String errorCode(RuntimeException failure) {
        if (failure instanceof PreferenceEmbeddingException embeddingFailure) {
            return embeddingFailure.getErrorCode();
        }
        return "INDEXING_FAILED";
    }
}
