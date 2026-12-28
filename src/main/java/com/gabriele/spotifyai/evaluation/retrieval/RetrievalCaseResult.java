package com.gabriele.spotifyai.evaluation.retrieval;

import java.util.List;
import java.util.Map;

/**
 * One query's ranking and scores.
 *
 * <p>Metric values are null when the case has no relevant label or the retrieval
 * call failed. {@code error} is set only when the subject failed.
 */
public record RetrievalCaseResult(
        String caseId,
        String category,
        String query,
        String split,
        List<String> rankedMemoryIds,
        Map<String, Integer> grades,
        List<RetrievedMemory> retrieved,
        Double nearestDistance,
        Double nearestRelevantDistance,
        Double nearestIrrelevantDistance,
        Double precisionAt3,
        Double precisionAt5,
        Double recallAt3,
        Double recallAt5,
        Double reciprocalRank,
        Double ndcgAt3,
        Double ndcgAt5,
        Double latencyMillis,
        String error) {

    public RetrievalCaseResult {
        rankedMemoryIds = rankedMemoryIds == null ? List.of() : List.copyOf(rankedMemoryIds);
        grades = grades == null ? Map.of() : Map.copyOf(grades);
        retrieved = retrieved == null ? List.of() : List.copyOf(retrieved);
        split = split == null || split.isBlank() ? null : split;
    }

    public int retrievedCount() {
        return retrieved.size();
    }
}
