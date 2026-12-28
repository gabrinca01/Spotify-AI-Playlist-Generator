package com.gabriele.spotifyai.application.port.out;

import com.gabriele.spotifyai.application.preference.RerankCandidate;
import com.gabriele.spotifyai.application.preference.RerankedMemory;

import java.util.List;

/**
 * Cross-encoder that scores a query against each candidate preference jointly.
 *
 * <p>The default production strategy {@code embedding-only-v1} does not use this port.
 * An explicitly configured experimental strategy may inject it. The bean remains off
 * unless {@code app.preferences.rerank.enabled=true}.
 *
 * <p>Every candidate is returned with a score. The port does not drop a low score
 * and it does not turn the score into a probability.
 */
public interface PreferenceMemoryRerankerPort {

    /**
     * @param query confirmed search text; not stored
     * @param candidates memories already retrieved for the authenticated user
     * @return one score per candidate, in the input order
     */
    List<RerankedMemory> rerank(String query, List<RerankCandidate> candidates);
}
