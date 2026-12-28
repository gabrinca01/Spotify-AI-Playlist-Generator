package com.gabriele.spotifyai.evaluation.retrieval;

import java.util.List;
import java.util.Map;

/**
 * Threshold trade-off for one retrieval run.
 *
 * <p>Operating points are chosen from the calibration split only. Validation
 * numbers describe those same thresholds and are not used to choose them.
 * Nothing here is written into production configuration.
 *
 * <p>{@code semanticVectors} is true only when the distances came from a real
 * embedding model. Cosine distance is not a probability.
 */
public record DistanceCalibrationReport(
        String datasetName,
        String datasetVersion,
        String embeddingProvider,
        String embeddingModel,
        int embeddingDimensions,
        boolean semanticVectors,
        int calibrationCases,
        int validationCases,
        int calibrationMemories,
        int validationMemories,
        DistanceDistribution calibrationDistances,
        DistanceDistribution validationDistances,
        List<ThresholdPoint> calibrationSweep,
        List<OperatingPoint> operatingPoints,
        List<ThresholdPoint> validationPoints,
        boolean reliableThreshold,
        String note,
        RetrievalMetrics.LatencySummary latency,
        List<QueryDistanceView> queries) {

    public DistanceCalibrationReport {
        calibrationSweep = calibrationSweep == null ? List.of() : List.copyOf(calibrationSweep);
        operatingPoints = operatingPoints == null ? List.of() : List.copyOf(operatingPoints);
        validationPoints = validationPoints == null ? List.of() : List.copyOf(validationPoints);
        queries = queries == null ? List.of() : List.copyOf(queries);
    }

    public record ThresholdPoint(
            double maxCosineDistance,
            String split,
            Double precisionAt3,
            Double precisionAt5,
            Double recallAt3,
            Double recallAt5,
            Double mrr,
            Double ndcgAt3,
            Double ndcgAt5,
            double coverage,
            Double abstentionRate,
            Double falseAcceptRate) {
    }

    public record OperatingPoint(String name, double maxCosineDistance, String rationale) {
    }

    public record DistanceDistribution(
            int queries,
            Double nearestMin,
            Double nearestMedian,
            Double nearestMax,
            Double nearestRelevantMin,
            Double nearestIrrelevantMin) {
    }

    /**
     * @param acceptedAt operating-point name to whether this hit's distance is within it
     */
    public record ScoredHit(
            String memoryId,
            int grade,
            int rank,
            Double cosineDistance,
            Map<String, Boolean> acceptedAt) {

        public ScoredHit {
            acceptedAt = acceptedAt == null ? Map.of() : Map.copyOf(acceptedAt);
        }
    }

    public record QueryDistanceView(
            String caseId,
            String split,
            String category,
            String query,
            boolean hasRelevantLabel,
            Double nearestDistance,
            Double nearestRelevantDistance,
            Double nearestIrrelevantDistance,
            int retrievedCount,
            List<ScoredHit> retrieved) {

        public QueryDistanceView {
            retrieved = retrieved == null ? List.of() : List.copyOf(retrieved);
        }
    }
}
