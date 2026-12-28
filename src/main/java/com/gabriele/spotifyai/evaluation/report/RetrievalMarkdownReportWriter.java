package com.gabriele.spotifyai.evaluation.report;

import com.gabriele.spotifyai.evaluation.retrieval.RetrievalCaseResult;
import com.gabriele.spotifyai.evaluation.retrieval.RetrievalEvalReport;
import com.gabriele.spotifyai.evaluation.retrieval.RetrievalMetrics;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Writes a readable retrieval evaluation report. */
public final class RetrievalMarkdownReportWriter {

    public Path write(RetrievalEvalReport report, Path directory) throws IOException {
        Files.createDirectories(directory);
        Path file = directory.resolve("retrieval-eval-" + report.runId() + ".md");
        Files.writeString(file, render(report), StandardCharsets.UTF_8);
        return file;
    }

    private static String render(RetrievalEvalReport report) {
        StringBuilder text = new StringBuilder();
        text.append("# Preference retrieval evaluation\n\n");
        if (!report.semanticVectors()) {
            text.append("These figures are not semantic-quality measurements. ");
            text.append("The ranking did not come from a real embedding provider.\n\n");
        } else if (!report.completed()) {
            text.append("A real embedding provider was selected, but the evaluation did not finish. ");
            text.append("Selecting a provider is not a completed semantic evaluation. ");
            text.append(report.unavailableReason() == null
                    ? "The run stopped before scoring."
                    : report.unavailableReason());
            text.append("\n\n");
        } else {
            text.append("Completed semantic-quality measurements from the configured embedding provider. ");
            text.append("Retrieved memories were scored as labelled data. They were not sent to the playlist planner.\n\n");
        }
        text.append("- Dataset: ").append(report.datasetName()).append(" ").append(report.datasetVersion()).append('\n');
        text.append("- Embedding provider: ").append(nullToDash(report.embeddingProvider())).append('\n');
        text.append("- Embedding model: ").append(nullToDash(report.embeddingModel())).append('\n');
        text.append("- Embedding dimensions: ").append(report.embeddingDimensions()).append('\n');
        text.append("- Started: ").append(report.startedAt()).append('\n');
        text.append("- Finished: ").append(report.finishedAt()).append('\n');
        text.append("- Total cases: ").append(report.totalCases()).append('\n');
        text.append("- Scored cases: ").append(report.scoredCases()).append('\n');
        text.append("- Undefined cases: ").append(report.undefinedCases()).append('\n');
        text.append("- Failed cases: ").append(report.failedCases()).append('\n');
        text.append("- Completed: ").append(report.completed()).append('\n');
        text.append("- Cosine distance is not a probability.\n");
        text.append("\n## Metrics\n\n");
        text.append("Precision@K divides by K. Recall@K, MRR and nDCG@K are omitted from the average ");
        text.append("when a query has no relevant label. nDCG uses gain `2^grade - 1` and a `log2(rank + 1)` discount.\n\n");
        if (report.metrics().isEmpty()) {
            text.append("No aggregate score was defined.\n");
        } else {
            for (Map.Entry<String, Double> metric : report.metrics().entrySet()) {
                text.append("- ").append(metric.getKey()).append(": ").append(format(metric.getValue())).append('\n');
            }
        }
        text.append("\n## Latency\n\n");
        RetrievalMetrics.LatencySummary latency = report.latency();
        if (latency == null) {
            text.append("No completed query latency was recorded.\n");
        } else {
            text.append("- Average: ").append(format(latency.averageMillis())).append(" ms\n");
            text.append("- Median: ").append(format(latency.medianMillis())).append(" ms\n");
            text.append("- p95: ").append(format(latency.p95Millis())).append(" ms\n");
        }
        text.append("\n## Cases\n\n");
        for (RetrievalCaseResult result : report.cases()) {
            text.append("### ").append(result.caseId()).append(" (").append(result.category()).append(")\n\n");
            text.append("Query: ").append(result.query()).append("\n\n");
            if (result.error() != null) {
                text.append("Error: ").append(result.error()).append("\n\n");
                continue;
            }
            text.append("Ranking: ");
            if (result.retrieved().isEmpty()) {
                text.append("(empty)");
            } else {
                List<String> labels = new ArrayList<>();
                for (var hit : result.retrieved()) {
                    labels.add(hit.cosineDistance() == null
                            ? hit.memoryId()
                            : hit.memoryId() + " (distance " + format(hit.cosineDistance()) + ")");
                }
                text.append(String.join(", ", labels));
            }
            text.append("\n\n");
            text.append("- Retrieved: ").append(result.retrievedCount()).append('\n');
            text.append("- Nearest distance: ").append(format(result.nearestDistance())).append('\n');
            text.append("- Nearest relevant distance: ").append(format(result.nearestRelevantDistance())).append('\n');
            text.append("- Nearest irrelevant distance: ").append(format(result.nearestIrrelevantDistance())).append('\n');
            text.append("- Precision@5: ").append(format(result.precisionAt5())).append('\n');
            text.append("- Recall@5: ").append(format(result.recallAt5())).append('\n');
            text.append("- MRR: ").append(format(result.reciprocalRank())).append('\n');
            text.append("- nDCG@5: ").append(format(result.ndcgAt5())).append('\n');
            text.append("- Latency: ").append(format(result.latencyMillis())).append(" ms\n\n");
        }
        return text.toString();
    }

    private static String format(Double value) {
        return value == null ? "n/a" : String.format("%.4f", value);
    }

    private static String nullToDash(String value) {
        return value == null || value.isBlank() ? "-" : value;
    }
}
