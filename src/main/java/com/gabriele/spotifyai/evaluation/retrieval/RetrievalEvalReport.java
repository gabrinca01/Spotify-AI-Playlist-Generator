package com.gabriele.spotifyai.evaluation.retrieval;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * Quality report for one retrieval evaluation run.
 *
 * <p>{@code semanticVectors} is true only when the subject used the configured
 * embedding provider. A scripted ranking used to test the harness keeps it false,
 * and those figures are not semantic-quality measurements.
 *
 * @param metrics named aggregate scores; a missing key means the score was undefined
 * @param latency query latency in milliseconds, or null when no query completed
 */
public record RetrievalEvalReport(
        String runId,
        Instant startedAt,
        Instant finishedAt,
        String datasetName,
        String datasetVersion,
        String embeddingProvider,
        String embeddingModel,
        int embeddingDimensions,
        boolean semanticVectors,
        boolean completed,
        String unavailableReason,
        List<Integer> cutoffs,
        int totalCases,
        int scoredCases,
        int undefinedCases,
        int failedCases,
        Map<String, Double> metrics,
        RetrievalMetrics.LatencySummary latency,
        List<RetrievalCaseResult> cases) {

    public RetrievalEvalReport {
        cutoffs = cutoffs == null ? List.of() : List.copyOf(cutoffs);
        metrics = metrics == null ? Map.of() : Map.copyOf(metrics);
        cases = cases == null ? List.of() : List.copyOf(cases);
    }
}
