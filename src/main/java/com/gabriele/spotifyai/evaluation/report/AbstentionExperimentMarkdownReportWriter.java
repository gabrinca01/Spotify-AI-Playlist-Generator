package com.gabriele.spotifyai.evaluation.report;

import com.gabriele.spotifyai.evaluation.retrieval.AbstentionExperimentReport;
import com.gabriele.spotifyai.evaluation.retrieval.AbstentionMetrics;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

/** Writes the Milestone 5 abstention comparison as Markdown. */
public final class AbstentionExperimentMarkdownReportWriter {

    public Path write(AbstentionExperimentReport report, Path directory) throws IOException {
        Files.createDirectories(directory);
        String version = report.datasetVersion() == null ? "unknown" : report.datasetVersion();
        Path file = directory.resolve("preference-retrieval-" + version + ".md");
        Files.writeString(file, render(report));
        return file;
    }

    private static String render(AbstentionExperimentReport report) {
        StringBuilder text = new StringBuilder();
        text.append("# Preference retrieval abstention experiment\n\n");
        text.append("This is an evaluation report. It does not change production search.\n\n");
        text.append("- Dataset: ").append(report.datasetName()).append(' ').append(report.datasetVersion()).append('\n');
        text.append("- Checksum: ").append(report.datasetChecksum()).append('\n');
        text.append("- Embedding: ").append(report.embeddingProvider()).append(' ')
                .append(report.embeddingModel()).append(' ').append(report.embeddingDimensions()).append("d\n");
        text.append("- Reranker: ").append(report.rerankerModel())
                .append(" measured=").append(report.rerankerMeasured()).append('\n');
        text.append("- Candidate sets match: ").append(report.candidateSetsMatch()).append('\n');
        text.append("- Generated: ").append(report.generatedAt()).append("\n\n");
        text.append(report.note()).append("\n\n");
        text.append("A reranker score is not a probability.\n\n");
        for (String split : new String[] {"calibration", "validation", "test"}) {
            text.append("## ").append(Character.toUpperCase(split.charAt(0))).append(split.substring(1)).append("\n\n");
            text.append("| Strategy | P@3 | P@5 | R@5 | MRR | nDCG@5 | Coverage | FA | FR | Acc P | Acc R |\n");
            text.append("| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |\n");
            for (AbstentionExperimentReport.StrategyResult strategy : report.strategies()) {
                AbstentionMetrics.Summary summary = switch (split) {
                    case "calibration" -> strategy.calibration();
                    case "validation" -> strategy.validation();
                    default -> strategy.test();
                };
                text.append("| ").append(strategy.label());
                text.append(" | ").append(format(summary.precisionAt3()));
                text.append(" | ").append(format(summary.precisionAt5()));
                text.append(" | ").append(format(summary.recallAt5()));
                text.append(" | ").append(format(summary.reciprocalRank()));
                text.append(" | ").append(format(summary.ndcgAt5()));
                text.append(" | ").append(format(summary.coverage()));
                text.append(" | ").append(format(summary.falseAcceptRate()));
                text.append(" | ").append(format(summary.falseRejectRate()));
                text.append(" | ").append(format(summary.acceptancePrecision()));
                text.append(" | ").append(format(summary.acceptanceRecall()));
                text.append(" |\n");
            }
            text.append('\n');
        }
        text.append("## Strategy formulas\n\n");
        for (AbstentionExperimentReport.StrategyResult strategy : report.strategies()) {
            text.append("- **").append(strategy.label()).append("** (`").append(strategy.strategyId()).append("`): ");
            text.append(strategy.formula());
            if (!strategy.parameters().isEmpty()) {
                text.append(" Parameters: ").append(strategy.parameters());
            }
            text.append('\n');
        }
        text.append("\nNo production threshold was selected.\n");
        return text.toString();
    }

    private static String format(Double value) {
        if (value == null) {
            return "";
        }
        return String.format(Locale.ROOT, "%.4f", value);
    }
}
