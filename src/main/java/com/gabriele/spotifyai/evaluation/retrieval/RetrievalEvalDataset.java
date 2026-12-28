package com.gabriele.spotifyai.evaluation.retrieval;

import java.util.List;

/**
 * Versioned synthetic retrieval dataset. It contains no Spotify catalogue data.
 *
 * @param name human-readable dataset name
 * @param version dataset version, changed when labels change
 * @param description what the dataset is for
 * @param cases labelled queries
 */
public record RetrievalEvalDataset(
        String name,
        String version,
        String description,
        List<RetrievalEvalCase> cases) {

    public RetrievalEvalDataset {
        cases = cases == null ? List.of() : List.copyOf(cases);
    }
}
