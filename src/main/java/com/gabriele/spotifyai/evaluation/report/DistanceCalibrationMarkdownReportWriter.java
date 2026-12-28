package com.gabriele.spotifyai.evaluation.report;

import com.gabriele.spotifyai.evaluation.retrieval.DistanceCalibrationReport;
import com.gabriele.spotifyai.evaluation.retrieval.DistanceCalibrationReport.OperatingPoint;
import com.gabriele.spotifyai.evaluation.retrieval.DistanceCalibrationReport.QueryDistanceView;
import com.gabriele.spotifyai.evaluation.retrieval.DistanceCalibrationReport.ScoredHit;
import com.gabriele.spotifyai.evaluation.retrieval.DistanceCalibrationReport.ThresholdPoint;
import com.gabriele.spotifyai.evaluation.retrieval.RetrievalMetrics;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

/** Writes the calibration and validation trade-off in Markdown. */
public final class DistanceCalibrationMarkdownReportWriter {

    public Path write(DistanceCalibrationReport report, Path directory) throws IOException {
        Files.createDirectories(directory);
        Path file = directory.resolve("distance-calibration-" + report.datasetVersion() + ".md");
        Files.writeString(file, render(report), StandardCharsets.UTF_8);
        return file;
    }

    private static String render(DistanceCalibrationReport report) {
        StringBuilder text = new StringBuilder();
        text.append("# Distance calibration\n\n");
        if (!report.semanticVectors()) {
            text.append("These figures are not semantic-quality measurements from BGE-M3 or any other real embedding provider.\n\n");
        } else if (!report.reliableThreshold()) {
            text.append("Real embedding distances were measured, and the calibration split does not support a reliable cutoff.\n\n");
        } else {
            text.append("Real embedding distances were measured. The operating points below are candidates, not a production default.\n\n");
        }
        text.append(report.note()).append("\n\n");
        text.append("- Dataset: ").append(report.datasetName()).append(' ').append(report.datasetVersion()).append('\n');
        text.append("- Embedding provider: ").append(report.embeddingProvider()).append('\n');
        text.append("- Embedding model: ").append(report.embeddingModel()).append('\n');
        text.append("- Embedding dimensions: ").append(report.embeddingDimensions()).append('\n');
        text.append("- Calibration cases: ").append(report.calibrationCases()).append('\n');
        text.append("- Validation cases: ").append(report.validationCases()).append('\n');
        text.append("- Calibration memories: ").append(report.calibrationMemories()).append('\n');
        text.append("- Validation memories: ").append(report.validationMemories()).append('\n');
        text.append("- Reliable threshold: ").append(report.reliableThreshold()).append('\n');
        RetrievalMetrics.LatencySummary latency = report.latency();
        if (latency == null) {
            text.append("- Latency: n/a\n");
        } else {
            text.append("- Average latency: ").append(format(latency.averageMillis())).append(" ms\n");
            text.append("- Median latency: ").append(format(latency.medianMillis())).append(" ms\n");
            text.append("- p95 latency: ").append(format(latency.p95Millis())).append(" ms\n");
        }
        text.append("\n## Calibration sweep\n\n");
        text.append("A result is accepted when cosine distance is less than or equal to the cutoff.\n\n");
        if (report.calibrationSweep().isEmpty()) {
            text.append("No sweep was run.\n");
        } else {
            for (ThresholdPoint point : report.calibrationSweep()) {
                text.append(line(point));
            }
        }
        text.append("\n## Operating points\n\n");
        if (report.operatingPoints().isEmpty()) {
            text.append("No operating point was identified.\n");
        }
        Map<Double, ThresholdPoint> validationByCutoff = new HashMap<>();
        for (ThresholdPoint point : report.validationPoints()) {
            validationByCutoff.put(point.maxCosineDistance(), point);
        }
        for (OperatingPoint point : report.operatingPoints()) {
            text.append("### ").append(point.name()).append("\n\n");
            text.append(point.rationale()).append("\n\n");
            text.append("- Cutoff: ").append(format(point.maxCosineDistance())).append('\n');
            ThresholdPoint calibration = find(report.calibrationSweep(), point.maxCosineDistance());
            ThresholdPoint validation = validationByCutoff.get(point.maxCosineDistance());
            text.append("- Calibration: ").append(calibration == null ? "n/a" : summary(calibration)).append('\n');
            text.append("- Validation: ").append(validation == null ? "n/a" : summary(validation)).append('\n');
        }
        text.append("\n## Queries\n\n");
        for (QueryDistanceView query : report.queries()) {
            text.append("### ").append(query.caseId()).append(" (").append(query.split()).append(")\n\n");
            text.append("Query: ").append(query.query()).append("\n\n");
            text.append("- Retrieved: ").append(query.retrievedCount()).append('\n');
            text.append("- Nearest: ").append(format(query.nearestDistance())).append('\n');
            text.append("- Nearest relevant: ").append(format(query.nearestRelevantDistance())).append('\n');
            text.append("- Nearest irrelevant: ").append(format(query.nearestIrrelevantDistance())).append('\n');
            for (ScoredHit hit : query.retrieved()) {
                text.append("- ").append(hit.rank()).append(". ").append(hit.memoryId())
                        .append(" grade ").append(hit.grade())
                        .append(" distance ").append(format(hit.cosineDistance()))
                        .append(' ').append(hit.acceptedAt()).append('\n');
            }
            text.append('\n');
        }
        return text.toString();
    }

    private static String line(ThresholdPoint point) {
        return "- " + format(point.maxCosineDistance()) + ": " + summary(point) + "\n";
    }

    private static String summary(ThresholdPoint point) {
        return "P@5 " + format(point.precisionAt5())
                + ", R@5 " + format(point.recallAt5())
                + ", MRR " + format(point.mrr())
                + ", nDCG@5 " + format(point.ndcgAt5())
                + ", coverage " + format(point.coverage())
                + ", abstention " + format(point.abstentionRate())
                + ", false-accept " + format(point.falseAcceptRate());
    }

    private static ThresholdPoint find(java.util.List<ThresholdPoint> points, double cutoff) {
        for (ThresholdPoint point : points) {
            if (point.maxCosineDistance() == cutoff) {
                return point;
            }
        }
        return null;
    }

    private static String format(Double value) {
        return value == null ? "n/a" : String.format("%.4f", value);
    }
}
