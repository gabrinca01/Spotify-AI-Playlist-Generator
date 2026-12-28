package com.gabriele.spotifyai.evaluation.retrieval;

import java.util.List;

/**
 * One labelled query and the synthetic memories it is judged against.
 *
 * @param id case id, unique in the dataset
 * @param category grouping such as paraphrase, mood, genre, restriction, ambiguous or unrelated
 * @param query natural-language search text
 * @param memories corpus for this query, including irrelevant distractors
 * @param split {@code calibration}, {@code validation} or {@code test}, or null when the dataset has no split
 */
public record RetrievalEvalCase(
        String id,
        String category,
        String query,
        List<RetrievalEvalMemory> memories,
        String split) {

    public RetrievalEvalCase(String id, String category, String query, List<RetrievalEvalMemory> memories) {
        this(id, category, query, memories, null);
    }

    public RetrievalEvalCase {
        memories = memories == null ? List.of() : List.copyOf(memories);
        split = split == null || split.isBlank() ? null : split;
    }

    /** True when at least one memory is graded relevant. */
    public boolean hasRelevantMemory() {
        for (RetrievalEvalMemory memory : memories) {
            if (memory.relevant()) {
                return true;
            }
        }
        return false;
    }
}
