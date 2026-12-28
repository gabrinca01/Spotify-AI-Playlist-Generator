package com.gabriele.spotifyai.evaluation.retrieval;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/**
 * Ranked memories for one query, plus the time spent on retrieval only.
 *
 * <p>{@code latency} does not include inserting or embedding the corpus.
 * A scripted subject can omit cosine distance. A live subject records the
 * distance returned by the search.
 */
public record RetrievalQueryResult(List<RetrievalHit> hits, Duration latency) {

    public RetrievalQueryResult {
        hits = hits == null ? List.of() : List.copyOf(hits);
        if (latency == null || latency.isNegative()) {
            throw new IllegalArgumentException("latency must be zero or positive");
        }
    }

    /** Scripted ranking. Distances are absent, so they cannot be calibrated. */
    public static RetrievalQueryResult labels(List<String> memoryIds, Duration latency) {
        List<RetrievalHit> hits = new ArrayList<>();
        if (memoryIds != null) {
            for (String memoryId : memoryIds) {
                hits.add(new RetrievalHit(memoryId, null));
            }
        }
        return new RetrievalQueryResult(hits, latency);
    }

    public List<String> rankedMemoryIds() {
        List<String> ids = new ArrayList<>();
        for (RetrievalHit hit : hits) {
            ids.add(hit.memoryId());
        }
        return List.copyOf(ids);
    }
}
