package com.gabriele.spotifyai.infrastructure.evaluation;

import com.gabriele.spotifyai.domain.user.UserId;

/**
 * Counts indexed embeddings for the evaluation user. Not a production port.
 */
@FunctionalInterface
interface EvalIndexedCorpus {

    /**
     * Confirmed INDEXED memories of {@code userId} whose vector model and dimension match.
     */
    long count(UserId userId, String model, int dimensions);
}
