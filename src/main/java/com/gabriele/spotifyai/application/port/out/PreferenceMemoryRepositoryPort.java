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
}
