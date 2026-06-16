package com.gabriele.spotifyai.application.port.out;

import com.gabriele.spotifyai.domain.generation.PlaylistGenerationHistory;
import com.gabriele.spotifyai.domain.user.UserId;

import java.util.List;

/**
 * Outbound port for generation history queries.
 */
public interface GenerationHistoryRepositoryPort {

    /**
     * Retrieves paginated generation history for a user.
     *
     * @param userId the user ID
     * @param page   zero-based page number
     * @param size   page size
     * @return history entries
     */
    List<PlaylistGenerationHistory> findByUserId(UserId userId, int page, int size);

    /**
     * Saves a history entry after generation completes.
     *
     * @param history the history entry
     */
    void save(PlaylistGenerationHistory history);
}
