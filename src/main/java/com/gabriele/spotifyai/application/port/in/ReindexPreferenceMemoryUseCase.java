package com.gabriele.spotifyai.application.port.in;

import com.gabriele.spotifyai.domain.preference.PreferenceMemoryId;

/**
 * Asks the indexing worker to index one confirmed preference again.
 *
 * <p>The owner is the authenticated user. This use case does not generate an embedding.
 */
public interface ReindexPreferenceMemoryUseCase {

    /**
     * Queues the memory when it is confirmed and not currently being indexed.
     * A memory that is already pending is left as it is.
     *
     * @param id memory owned by the authenticated user
     */
    void request(PreferenceMemoryId id);
}
