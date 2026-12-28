package com.gabriele.spotifyai.evaluation.report;

import com.gabriele.spotifyai.evaluation.retrieval.RerankComparisonReport;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

/** Writes the experimental rerank comparison as Markdown. */
public final class RerankComparisonMarkdownReportWriter {

    public Path write(RerankComparisonReport report, Path directory) throws IOException {
        Files.createDirectories(directory);
        Path file = directory.resolve("rerank-comparison.md");
        Files.writeString(file, render(report));
        return file;
    }

    private static String render(RerankComparisonReport report) {
        StringBuilder text = new StringBuilder();
        text.append("# Cross-encoder rerank comparison\n\n");
        text.append("This is an experiment. It does not change production search.\n\n");
        text.append("Reranker model: ").append(report.rerankerModel()).append('\n');
        text.append("Measured by a local cross-encoder: ").append(report.rerankerMeasured()).append('\n');
        text.append("Candidate sets match: ").append(report.candidateSetsMatch()).append('\n');
        text.append("Distances measured: ").append(report.distancesMeasured()).append('\n');
        text.append("Reliable score floor: ").append(report.reliableScoreCutoff()).append('\n');
        text.append('\n').append(report.note()).append("\n\n");
        text.append("A reranker score is not a probability.\n\n");
        text.append("## Strategies\n\n");
        text.append("| Strategy | Split | Cutoff | P@3 | P@5 | R@3 | R@5 | MRR | nDCG@3 | nDCG@5 | Coverage | Abstention | False accept |\n");
        text.append("| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |\n");
        for (RerankComparisonReport.StrategyMetrics row : report.strategies()) {
            append(text, row);
        }
        text.append("\n## Score floors chosen on calibration\n\n");
        for (RerankComparisonReport.ScoreOperatingPoint point : report.scoreOperatingPoints()) {
            text.append("- ").append(point.name()).append(" at ").append(format(point.minimumScore()));
            text.append(": ").append(point.rationale()).append('\n');
        }
        if (!report.validationAtScorePoints().isEmpty()) {
            text.append("\n## Same floors on validation\n\n");
            text.append("| Strategy | Split | Cutoff | P@3 | P@5 | R@3 | R@5 | MRR | nDCG@3 | nDCG@5 | Coverage | Abstention | False accept |\n");
            text.append("| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |\n");
            for (RerankComparisonReport.StrategyMetrics row : report.validationAtScorePoints()) {
                append(text, row);
            }
        }
        text.append("\nNo production threshold was selected.\n");
        return text.toString();
    }

    private static void append(StringBuilder text, RerankComparisonReport.StrategyMetrics row) {
        text.append("| ").append(row.strategy());
        text.append(" | ").append(row.split());
        text.append(" | ").append(row.cutoff() == null ? "" : format(row.cutoff()));
        text.append(" | ").append(format(row.precisionAt3()));
        text.append(" | ").append(format(row.precisionAt5()));
        text.append(" | ").append(format(row.recallAt3()));
        text.append(" | ").append(format(row.recallAt5()));
        text.append(" | ").append(format(row.reciprocalRank()));
        text.append(" | ").append(format(row.ndcgAt3()));
        text.append(" | ").append(format(row.ndcgAt5()));
        text.append(" | ").append(format(row.coverage()));
        text.append(" | ").append(format(row.abstentionRate()));
        text.append(" | ").append(format(row.falseAcceptRate()));
        text.append(" |\n");
    }

    private static String format(Double value) {
        if (value == null) {
            return "";
        }
        return String.format(Locale.ROOT, "%.4f", value);
    }
}
