package com.gabriele.spotifyai.evaluation.report;

import com.gabriele.spotifyai.evaluation.retrieval.LatencyStats;
import com.gabriele.spotifyai.evaluation.retrieval.RetrievalBenchmarkReport;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

public final class RetrievalBenchmarkMarkdownReportWriter {

    private RetrievalBenchmarkMarkdownReportWriter() {
    }

    public static void write(Path path, RetrievalBenchmarkReport report) throws IOException {
        StringBuilder md = new StringBuilder();
        md.append("# ").append(report.title()).append("\n\n");
        if (!report.executedAt().isBlank()) {
            md.append("Executed at: `").append(report.executedAt()).append("`\n\n");
        }
        if (!report.environment().isBlank()) {
            md.append("Environment: ").append(report.environment()).append("\n\n");
        }
        md.append(report.notes()).append("\n\n");
        md.append("## Configuration latency\n\n");
        md.append("| Config | Candidates | success | failures | mean | p50 | p95 | p99 | min | max |\n");
        md.append("|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|\n");
        for (RetrievalBenchmarkReport.ConfigurationResult config : report.configurations()) {
            LatencyStats.Snapshot total = config.total();
            md.append("| ").append(config.name())
                    .append(" | ").append(config.candidateLimit())
                    .append(" | ").append(total.requests())
                    .append(" | ").append(total.failures())
                    .append(" | ").append(fmt(total.meanMs()))
                    .append(" | ").append(fmt(total.p50Ms()))
                    .append(" | ").append(fmt(total.p95Ms()))
                    .append(" | ").append(fmt(total.p99Ms()))
                    .append(" | ").append(fmt(total.minMs()))
                    .append(" | ").append(fmt(total.maxMs()))
                    .append(" |\n");
        }
        md.append("\n### Stage breakdown (mean ms)\n\n");
        md.append("| Config | Embedding | Vector search | Rerank | Abstention |\n");
        md.append("|---|---:|---:|---:|---:|\n");
        for (RetrievalBenchmarkReport.ConfigurationResult config : report.configurations()) {
            md.append("| ").append(config.name())
                    .append(" | ").append(fmt(config.embedding().meanMs()))
                    .append(" | ").append(fmt(config.vectorSearch().meanMs()))
                    .append(" | ").append(fmt(config.rerank().meanMs()))
                    .append(" | ").append(fmt(config.abstention().meanMs()))
                    .append(" |\n");
        }
        md.append("\n## Concurrency\n\n");
        md.append("| Strategy | Concurrency | success | failures | Throughput/s | Timeout rate | Error rate | p50 | p95 | p99 |\n");
        md.append("|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|\n");
        for (RetrievalBenchmarkReport.ConcurrencyResult concurrency : report.concurrency()) {
            md.append("| ").append(concurrency.strategy())
                    .append(" | ").append(concurrency.concurrency())
                    .append(" | ").append(concurrency.latency().requests())
                    .append(" | ").append(concurrency.latency().failures())
                    .append(" | ").append(fmt(concurrency.throughputPerSecond()))
                    .append(" | ").append(fmt(concurrency.timeoutRate()))
                    .append(" | ").append(fmt(concurrency.errorRate()))
                    .append(" | ").append(fmt(concurrency.latency().p50Ms()))
                    .append(" | ").append(fmt(concurrency.latency().p95Ms()))
                    .append(" | ").append(fmt(concurrency.latency().p99Ms()))
                    .append(" |\n");
        }
        md.append("\n### Concurrent stage breakdown (mean ms)\n\n");
        md.append("| Strategy | Concurrency | Embedding | Vector search | Rerank |\n");
        md.append("|---|---:|---:|---:|---:|\n");
        for (RetrievalBenchmarkReport.ConcurrencyResult concurrency : report.concurrency()) {
            md.append("| ").append(concurrency.strategy())
                    .append(" | ").append(concurrency.concurrency())
                    .append(" | ").append(fmt(concurrency.embedding().meanMs()))
                    .append(" | ").append(fmt(concurrency.vectorSearch().meanMs()))
                    .append(" | ").append(fmt(concurrency.rerank().meanMs()))
                    .append(" |\n");
        }
        md.append("\n## Latency budget proposal\n\n");
        md.append(report.latencyBudgetNotes()).append('\n');
        Files.createDirectories(path.getParent());
        Files.writeString(path, md.toString(), StandardCharsets.UTF_8);
    }

    private static String fmt(double value) {
        return String.format(Locale.ROOT, "%.2f", value);
    }
}
