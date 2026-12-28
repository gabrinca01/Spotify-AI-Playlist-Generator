package com.gabriele.spotifyai.evaluation.retrieval;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * Per-case signals shared by every abstention strategy.
 *
 * <p>Embedding distances are lower-is-closer. Reranker scores are raw logits,
 * higher-is-more-relevant, and are not probabilities.
 */
public record AbstentionCaseSignals(
        String caseId,
        String category,
        String query,
        String split,
        boolean hasRelevantLabel,
        Map<String, Integer> grades,
        List<RetrievedMemory> baseline,
        List<RerankScore> rerankScores,
        Double bestDistance,
        Double secondDistance,
        Double embeddingMargin,
        Double bestRerankScore,
        Double secondRerankScore,
        Double rerankMargin,
        List<String> rerankedIds,
        boolean candidateSetMatches) {

    public AbstentionCaseSignals {
        grades = grades == null ? Map.of() : Map.copyOf(grades);
        baseline = baseline == null ? List.of() : List.copyOf(baseline);
        rerankScores = rerankScores == null ? List.of() : List.copyOf(rerankScores);
        rerankedIds = rerankedIds == null ? List.of() : List.copyOf(rerankedIds);
    }

    public static AbstentionCaseSignals from(
            RetrievalCaseResult result, List<RerankScore> scores) {
        List<RetrievedMemory> baseline = result.retrieved();
        Double d1 = null;
        Double d2 = null;
        if (!baseline.isEmpty() && baseline.get(0).cosineDistance() != null) {
            d1 = baseline.get(0).cosineDistance();
        }
        if (baseline.size() > 1 && baseline.get(1).cosineDistance() != null) {
            d2 = baseline.get(1).cosineDistance();
        }
        Double embMargin = d1 != null && d2 != null ? d2 - d1 : null;

        Map<String, Double> byId = new java.util.LinkedHashMap<>();
        boolean matches = true;
        if (scores == null) {
            matches = baseline.isEmpty();
        } else {
            for (RerankScore score : scores) {
                if (!Double.isFinite(score.score()) || byId.put(score.memoryId(), score.score()) != null) {
                    matches = false;
                }
            }
            if (byId.size() != baseline.size()) {
                matches = false;
            }
            for (RetrievedMemory memory : baseline) {
                if (!byId.containsKey(memory.memoryId())) {
                    matches = false;
                }
            }
        }

        List<Scored> scored = new ArrayList<>();
        if (matches && scores != null) {
            for (RetrievedMemory memory : baseline) {
                scored.add(new Scored(memory.memoryId(), byId.get(memory.memoryId()), memory.rank()));
            }
            scored.sort(Comparator.comparingDouble(Scored::score).reversed()
                    .thenComparingInt(Scored::originalRank));
        }
        Double s1 = scored.isEmpty() ? null : scored.get(0).score();
        Double s2 = scored.size() < 2 ? null : scored.get(1).score();
        Double rrMargin = s1 != null && s2 != null ? s1 - s2 : null;
        List<String> reranked = new ArrayList<>();
        for (Scored row : scored) {
            reranked.add(row.memoryId());
        }
        boolean relevant = false;
        for (int grade : result.grades().values()) {
            if (grade >= RetrievalMetrics.RELEVANT_AT_LEAST) {
                relevant = true;
                break;
            }
        }
        return new AbstentionCaseSignals(
                result.caseId(), result.category(), result.query(), result.split(), relevant,
                result.grades(), baseline, scores == null ? List.of() : scores,
                d1, d2, embMargin, s1, s2, rrMargin, reranked, matches);
    }

    public List<String> baselineIds() {
        List<String> ids = new ArrayList<>();
        for (RetrievedMemory memory : baseline) {
            ids.add(memory.memoryId());
        }
        return ids;
    }

    public List<String> idsWithinDistance(double maxDistance) {
        List<String> ids = new ArrayList<>();
        for (RetrievedMemory memory : baseline) {
            if (memory.cosineDistance() != null && memory.cosineDistance() <= maxDistance) {
                ids.add(memory.memoryId());
            }
        }
        return ids;
    }

    public List<String> idsAtOrAboveScore(double minimumScore) {
        List<String> ids = new ArrayList<>();
        Map<String, Double> byId = new java.util.HashMap<>();
        for (RerankScore score : rerankScores) {
            byId.put(score.memoryId(), score.score());
        }
        for (String id : rerankedIds) {
            Double score = byId.get(id);
            if (score != null && score >= minimumScore) {
                ids.add(id);
            }
        }
        return ids;
    }

    private record Scored(String memoryId, double score, int originalRank) {
    }
}
