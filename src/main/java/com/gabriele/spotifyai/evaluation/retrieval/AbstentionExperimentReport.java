package com.gabriele.spotifyai.evaluation.retrieval;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * Milestone 5 abstention comparison. Thresholds are chosen on calibration only.
 */
public record AbstentionExperimentReport(
        String datasetName,
        String datasetVersion,
        String datasetChecksum,
        String embeddingProvider,
        String embeddingModel,
        int embeddingDimensions,
        String rerankerModel,
        boolean rerankerMeasured,
        boolean candidateSetsMatch,
        Instant generatedAt,
        String note,
        List<StrategyResult> strategies,
        List<CaseDetail> cases) {

    public AbstentionExperimentReport {
        strategies = strategies == null ? List.of() : List.copyOf(strategies);
        cases = cases == null ? List.of() : List.copyOf(cases);
    }

    public record StrategyResult(
            String strategyId,
            String label,
            String formula,
            Map<String, Double> parameters,
            AbstentionMetrics.Summary calibration,
            AbstentionMetrics.Summary validation,
            AbstentionMetrics.Summary test) {

        public StrategyResult {
            parameters = parameters == null ? Map.of() : Map.copyOf(parameters);
        }
    }

    public record CaseDetail(
            String caseId,
            String split,
            String category,
            String query,
            boolean hasRelevantLabel,
            Double bestDistance,
            Double embeddingMargin,
            Double bestRerankScore,
            Double rerankMargin,
            Map<String, Boolean> acceptedByStrategy,
            Map<String, List<String>> acceptedIdsByStrategy) {

        public CaseDetail {
            acceptedByStrategy = acceptedByStrategy == null ? Map.of() : Map.copyOf(acceptedByStrategy);
            acceptedIdsByStrategy = acceptedIdsByStrategy == null ? Map.of() : Map.copyOf(acceptedIdsByStrategy);
        }
    }
}
