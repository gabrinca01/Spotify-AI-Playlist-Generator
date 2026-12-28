package com.gabriele.spotifyai.evaluation.report;

import com.gabriele.spotifyai.evaluation.retrieval.LatencyStats;
import com.gabriele.spotifyai.evaluation.retrieval.RetrievalBenchmarkReport;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

public final class RetrievalBenchmarkJsonReportWriter {

    private RetrievalBenchmarkJsonReportWriter() {
    }

    public static void write(Path path, RetrievalBenchmarkReport report) throws IOException {
        StringBuilder json = new StringBuilder();
        json.append("{\n");
        json.append("  \"title\": ").append(quote(report.title())).append(",\n");
        json.append("  \"executedAt\": ").append(quote(report.executedAt())).append(",\n");
        json.append("  \"environment\": ").append(quote(report.environment())).append(",\n");
        json.append("  \"notes\": ").append(quote(report.notes())).append(",\n");
        json.append("  \"configurations\": [\n");
        for (int i = 0; i < report.configurations().size(); i++) {
            RetrievalBenchmarkReport.ConfigurationResult config = report.configurations().get(i);
            json.append("    {\n");
            json.append("      \"name\": ").append(quote(config.name())).append(",\n");
            json.append("      \"candidateLimit\": ").append(config.candidateLimit()).append(",\n");
            appendStats(json, "total", config.total());
            json.append(",\n");
            appendStats(json, "embedding", config.embedding());
            json.append(",\n");
            appendStats(json, "vectorSearch", config.vectorSearch());
            json.append(",\n");
            appendStats(json, "rerank", config.rerank());
            json.append(",\n");
            appendStats(json, "abstention", config.abstention());
            json.append("\n    }");
            if (i + 1 < report.configurations().size()) {
                json.append(',');
            }
            json.append('\n');
        }
        json.append("  ],\n");
        json.append("  \"concurrency\": [\n");
        for (int i = 0; i < report.concurrency().size(); i++) {
            RetrievalBenchmarkReport.ConcurrencyResult concurrency = report.concurrency().get(i);
            json.append("    {\n");
            json.append("      \"strategy\": ").append(quote(concurrency.strategy())).append(",\n");
            json.append("      \"concurrency\": ").append(concurrency.concurrency()).append(",\n");
            json.append("      \"throughputPerSecond\": ")
                    .append(String.format(Locale.ROOT, "%.4f", concurrency.throughputPerSecond()))
                    .append(",\n");
            json.append("      \"timeoutRate\": ")
                    .append(String.format(Locale.ROOT, "%.4f", concurrency.timeoutRate()))
                    .append(",\n");
            json.append("      \"errorRate\": ")
                    .append(String.format(Locale.ROOT, "%.4f", concurrency.errorRate()))
                    .append(",\n");
            appendStats(json, "latency", concurrency.latency());
            json.append(",\n");
            appendStats(json, "embedding", concurrency.embedding());
            json.append(",\n");
            appendStats(json, "vectorSearch", concurrency.vectorSearch());
            json.append(",\n");
            appendStats(json, "rerank", concurrency.rerank());
            json.append("\n    }");
            if (i + 1 < report.concurrency().size()) {
                json.append(',');
            }
            json.append('\n');
        }
        json.append("  ]\n");
        json.append("}\n");
        Files.createDirectories(path.getParent());
        Files.writeString(path, json.toString(), StandardCharsets.UTF_8);
    }

    private static void appendStats(StringBuilder json, String name, LatencyStats.Snapshot stats) {
        json.append("      \"").append(name).append("\": {\n");
        json.append("        \"successfulRequests\": ").append(stats.requests()).append(",\n");
        json.append("        \"failedRequests\": ").append(stats.failures()).append(",\n");
        json.append("        \"requests\": ").append(stats.requests() + stats.failures()).append(",\n");
        json.append("        \"failures\": ").append(stats.failures()).append(",\n");
        json.append("        \"meanMs\": ").append(fmt(stats.meanMs())).append(",\n");
        json.append("        \"p50Ms\": ").append(fmt(stats.p50Ms())).append(",\n");
        json.append("        \"p95Ms\": ").append(fmt(stats.p95Ms())).append(",\n");
        json.append("        \"p99Ms\": ").append(fmt(stats.p99Ms())).append(",\n");
        json.append("        \"minMs\": ").append(fmt(stats.minMs())).append(",\n");
        json.append("        \"maxMs\": ").append(fmt(stats.maxMs())).append('\n');
        json.append("      }");
    }

    private static String fmt(double value) {
        return String.format(Locale.ROOT, "%.4f", value);
    }

    private static String quote(String value) {
        String safe = value == null ? "" : value
                .replace("\\", "\\\\")
                .replace("\"", "\\\"")
                .replace("\n", "\\n")
                .replace("\r", "");
        return "\"" + safe + "\"";
    }
}
