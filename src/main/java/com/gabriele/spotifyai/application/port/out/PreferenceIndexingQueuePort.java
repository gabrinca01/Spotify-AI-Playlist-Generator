package com.gabriele.spotifyai.application.port.out;

import com.gabriele.spotifyai.application.preference.StaleIndexingClaim;
import com.gabriele.spotifyai.domain.preference.PreferenceMemoryId;

import java.time.Instant;
import java.util.List;

/**
 * Finds preference memories the indexer may work on. Results are ids only.
 * Pending suggestions, rejected memories and indexed memories are never returned.
 */
public interface PreferenceIndexingQueuePort {

    /**
     * Confirmed memories waiting to be claimed, oldest first.
     */
    List<PreferenceMemoryId> findPending(int limit);

    /**
     * Confirmed failures whose retry time has arrived and whose attempt budget remains.
     */
    List<PreferenceMemoryId> findDueRetries(int limit, int maxAttempts, Instant now);

    /**
     * Confirmed memories still marked processing after {@code staleBefore}.
     */
    List<StaleIndexingClaim> findStaleProcessing(int limit, Instant staleBefore);

    /**
     * Atomically moves one due failure back to {@code PENDING}. A concurrent requeue
     * updates nothing.
     *
     * @return {@code true} when this call changed the row
     */
    boolean requeue(PreferenceMemoryId id, int maxAttempts, Instant now);

    /**
     * Atomically closes an abandoned processing claim. {@code nextRetryAt} is null when
     * the attempt budget is spent. The row must still be processing, confirmed, older
     * than {@code staleBefore}, and still on {@code attempts}.
     *
     * @return {@code true} when this call changed the row
     */
    boolean recoverStale(PreferenceMemoryId id, Instant staleBefore, int attempts, Instant now,
                         Instant nextRetryAt, String errorCode);
}
