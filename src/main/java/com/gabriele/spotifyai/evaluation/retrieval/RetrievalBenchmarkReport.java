package com.gabriele.spotifyai.evaluation.retrieval;

import java.util.List;

/**
 * Opt-in retrieval performance benchmark report. Not a quality evaluation.
 */
public record RetrievalBenchmarkReport(
        String title,
        String notes,
        String executedAt,
        String environment,
        List<ConfigurationResult> configurations,
        List<ConcurrencyResult> concurrency,
        String latencyBudgetNotes) {

    public RetrievalBenchmarkReport {
        configurations = configurations == null ? List.of() : List.copyOf(configurations);
        concurrency = concurrency == null ? List.of() : List.copyOf(concurrency);
        title = title == null ? "Preference retrieval benchmark" : title;
        notes = notes == null ? "" : notes;
        executedAt = executedAt == null ? "" : executedAt;
        environment = environment == null ? "" : environment;
        latencyBudgetNotes = latencyBudgetNotes == null ? "" : latencyBudgetNotes;
    }

    public record ConfigurationResult(
            String name,
            int candidateLimit,
            LatencyStats.Snapshot total,
            LatencyStats.Snapshot embedding,
            LatencyStats.Snapshot vectorSearch,
            LatencyStats.Snapshot rerank,
            LatencyStats.Snapshot abstention) {
    }

    public record ConcurrencyResult(
            String strategy,
            int concurrency,
            double throughputPerSecond,
            double timeoutRate,
            double errorRate,
            LatencyStats.Snapshot latency,
            LatencyStats.Snapshot embedding,
            LatencyStats.Snapshot vectorSearch,
            LatencyStats.Snapshot rerank) {

        public ConcurrencyResult {
            strategy = strategy == null || strategy.isBlank() ? "embedding-only-v1" : strategy;
            embedding = embedding == null ? empty() : embedding;
            vectorSearch = vectorSearch == null ? empty() : vectorSearch;
            rerank = rerank == null ? empty() : rerank;
        }

        private static LatencyStats.Snapshot empty() {
            return new LatencyStats.Snapshot(0, 0, 0, 0, 0, 0, 0, 0);
        }
    }
}
