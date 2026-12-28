package com.gabriele.spotifyai.evaluation.report;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.gabriele.spotifyai.evaluation.retrieval.RerankComparisonReport;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** Writes the experimental rerank comparison. It does not replace the baseline reports. */
public final class RerankComparisonJsonReportWriter {

    private final ObjectMapper objectMapper;

    public RerankComparisonJsonReportWriter() {
        this.objectMapper = new ObjectMapper().enable(SerializationFeature.INDENT_OUTPUT);
    }

    public Path write(RerankComparisonReport report, Path directory) throws IOException {
        Files.createDirectories(directory);
        Path file = directory.resolve("rerank-comparison.json");
        objectMapper.writerWithDefaultPrettyPrinter().writeValue(file.toFile(), report);
        return file;
    }
}
