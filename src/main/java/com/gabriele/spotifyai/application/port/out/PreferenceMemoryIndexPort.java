package com.gabriele.spotifyai.application.port.out;

import com.gabriele.spotifyai.application.preference.EmbeddingVector;
import com.gabriele.spotifyai.domain.preference.PreferenceMemoryId;
import com.gabriele.spotifyai.domain.user.UserId;

/**
 * Stores one embedding for a canonical preference memory.
 *
 * <p>Generating the numbers is {@link PreferenceEmbeddingPort}. This port only writes
 * them. Confirming a preference does not call it. The indexing use case does.
 */
public interface PreferenceMemoryIndexPort {

    /**
     * Inserts the embedding or replaces the one already stored for {@code memoryId}.
     * The stored owner is not changed. A different owner is rejected.
     *
     * @param memoryId    canonical memory
     * @param owner       user who owns that memory
     * @param vector      validated embedding
     * @param contentHash 64 hex characters of the canonical text that was embedded.
     *                    The column is required so a later edit can see a stale vector.
     */
    void upsert(PreferenceMemoryId memoryId, UserId owner, EmbeddingVector vector, String contentHash);
}
