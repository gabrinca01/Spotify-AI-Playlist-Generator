package com.gabriele.spotifyai.application.port.out;

import com.gabriele.spotifyai.domain.preference.ConfirmationStatus;
import com.gabriele.spotifyai.domain.preference.PreferenceMemory;
import com.gabriele.spotifyai.domain.preference.PreferenceMemoryId;
import com.gabriele.spotifyai.domain.user.UserId;

import java.util.List;
import java.util.Optional;

/**
 * Outbound port for canonical free-text preference memories. Every read and delete is
 * scoped by the owner's {@link UserId}.
 */
public interface PreferenceMemoryRepositoryPort {

    /**
     * Inserts newly created memories.
     *
     * @return the stored memories
     */
    List<PreferenceMemory> insertAll(List<PreferenceMemory> memories);

    /**
     * Returns the user's memories with the given status, oldest first.
     */
    List<PreferenceMemory> findByUserIdAndStatus(UserId userId, ConfirmationStatus status);

    long countByUserIdAndStatus(UserId userId, ConfirmationStatus status);

    /**
     * Loads one memory only when it belongs to {@code userId}. An id that exists for
     * another user is indistinguishable from an id that does not exist.
     */
    Optional<PreferenceMemory> findByIdAndUserId(PreferenceMemoryId id, UserId userId);

    /**
     * Writes a status transition that started from {@link ConfirmationStatus#PENDING}.
     * The update matches {@code id}, {@code userId} and a still-pending row, so a
     * concurrent confirm or reject, or another user's id, changes nothing.
     *
     * @return {@code true} when the pending row was updated
     */
    boolean updateFromPending(PreferenceMemory memory);

    /**
     * Deletes every memory owned by the user, whatever its status.
     *
     * @return number of deleted memories
     */
    int deleteAllByUserId(UserId userId);

    /**
     * Loads one memory by its id. The owner is the one stored with the row.
     * Callers that act for an authenticated user use {@link #findByIdAndUserId}.
     */
    Optional<PreferenceMemory> findById(PreferenceMemoryId id);

    /**
     * Atomically moves one confirmed {@link com.gabriele.spotifyai.domain.preference.IndexingStatus#PENDING}
     * memory to {@code PROCESSING} and counts the attempt. A row that is already
     * processing, indexed, failed, or not confirmed is left unchanged.
     *
     * @return the claimed memory when this call won, otherwise empty
     */
    Optional<PreferenceMemory> claimForIndexing(PreferenceMemoryId id);

    /**
     * Moves a memory this process claimed from {@code PROCESSING} to {@code INDEXED}.
     *
     * @return {@code true} when the processing row was updated
     */
    boolean markIndexed(PreferenceMemoryId id);

    /**
     * Moves a memory this process claimed from {@code PROCESSING} to {@code FAILED}.
     * {@code errorCode} is a short stable code, not a message and not the preference text.
     * {@code nextRetryAt} is null when no further attempt will be scheduled.
     *
     * @return {@code true} when the processing row was updated
     */
    boolean markIndexingFailed(PreferenceMemoryId id, String errorCode, java.time.Instant nextRetryAt);

    /**
     * Attempts already counted for this memory, including a claim that just succeeded.
     */
    int indexingAttempts(PreferenceMemoryId id);

    /**
     * Starts a new indexing cycle for a confirmed memory that is {@code INDEXED} or
     * {@code FAILED}. Sets the status to {@code PENDING}, clears the retry time, the
     * error code and the processing timestamp, and resets {@code indexing_attempts}.
     * The attempt count belongs to the current cycle. A row that is pending, processing,
     * unconfirmed, or owned by someone else is left unchanged.
     *
     * @return {@code true} when this call changed the row
     */
    boolean requeueForManualIndexing(PreferenceMemoryId id, UserId userId);
}
