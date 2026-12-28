package com.gabriele.spotifyai.application.port.out;

import com.gabriele.spotifyai.application.dto.result.PreferenceMemoryMatch;
import com.gabriele.spotifyai.application.preference.EmbeddingVector;
import com.gabriele.spotifyai.domain.user.UserId;

import java.util.List;

/**
 * Exact nearest-neighbour search over one user's confirmed, indexed preference memories.
 *
 * <p>The query vector is transient. This port does not store it and does not create a
 * preference memory. Implementations must apply the user id inside the query itself.
 */
public interface PreferenceMemorySearchPort {

    /**
     * @param owner confirmed owner, taken from the authenticated session
     * @param query transient embedding of the user's search text; its model selects which stored vectors are comparable
     * @param limit maximum rows, from 1 to 10
     * @return closest matches, cosine distance ascending; empty when the user has none
     */
    List<PreferenceMemoryMatch> search(UserId owner, EmbeddingVector query, int limit);
}
