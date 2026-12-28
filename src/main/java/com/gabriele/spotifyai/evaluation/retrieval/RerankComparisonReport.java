package com.gabriele.spotifyai.evaluation.retrieval;

import java.util.List;

/**
 * Experimental comparison of BGE-M3 order, cosine-distance cutoffs, and
 * cross-encoder reranking. It does not select a production threshold.
 */
public record RerankComparisonReport(
        String rerankerModel,
        boolean rerankerMeasured,
        int configuredCandidateLimit,
        boolean candidateSetsMatch,
        boolean distancesMeasured,
        boolean reliableScoreCutoff,
        List<StrategyMetrics> strategies,
        List<ScoreOperatingPoint> scoreOperatingPoints,
        List<StrategyMetrics> validationAtScorePoints,
        String note,
        List<QueryComparison> queries) {

    public RerankComparisonReport {
        strategies = strategies == null ? List.of() : List.copyOf(strategies);
        scoreOperatingPoints = scoreOperatingPoints == null ? List.of() : List.copyOf(scoreOperatingPoints);
        validationAtScorePoints = validationAtScorePoints == null ? List.of() : List.copyOf(validationAtScorePoints);
        queries = queries == null ? List.of() : List.copyOf(queries);
    }

    /**
     * Ranking and abstention numbers for one strategy on one split.
     * A null metric means the split had no labelled query. A null cutoff means
     * the strategy did not drop candidates.
     */
    public record StrategyMetrics(
            String strategy,
            String split,
            Double cutoff,
            Double precisionAt3,
            Double precisionAt5,
            Double recallAt3,
            Double recallAt5,
            Double reciprocalRank,
            Double ndcgAt3,
            Double ndcgAt5,
            double coverage,
            Double abstentionRate,
            Double falseAcceptRate) {
    }

    /**
     * A score floor chosen only from the calibration split.
     * A candidate is kept when its score is greater than or equal to {@code minimumScore}.
     */
    public record ScoreOperatingPoint(
            String name,
            double minimumScore,
            String rationale,
            StrategyMetrics calibration) {
    }

    /** One query's two orders. Preference text is not included. */
    public record QueryComparison(
            String caseId,
            String split,
            String query,
            boolean candidateSetMatches,
            List<String> baselineIds,
            List<String> rerankedIds,
            List<HitScore> hits) {

        public QueryComparison {
            baselineIds = baselineIds == null ? List.of() : List.copyOf(baselineIds);
            rerankedIds = rerankedIds == null ? List.of() : List.copyOf(rerankedIds);
            hits = hits == null ? List.of() : List.copyOf(hits);
        }
    }

    /** Grade, distance, and raw rerank score for one memory id. */
    public record HitScore(
            String memoryId,
            int grade,
            int originalRank,
            Double cosineDistance,
            Double score) {
    }
}
