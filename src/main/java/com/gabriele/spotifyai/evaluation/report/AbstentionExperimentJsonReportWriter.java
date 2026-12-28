package com.gabriele.spotifyai.evaluation.report;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.gabriele.spotifyai.evaluation.retrieval.AbstentionExperimentReport;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** Writes the Milestone 5 abstention comparison as JSON. */
public final class AbstentionExperimentJsonReportWriter {

    private final ObjectMapper objectMapper;

    public AbstentionExperimentJsonReportWriter() {
        this.objectMapper = new ObjectMapper()
                .registerModule(new JavaTimeModule())
                .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
                .enable(SerializationFeature.INDENT_OUTPUT);
    }

    public Path write(AbstentionExperimentReport report, Path directory) throws IOException {
        Files.createDirectories(directory);
        String version = report.datasetVersion() == null ? "unknown" : report.datasetVersion();
        Path file = directory.resolve("preference-retrieval-" + version + ".json");
        objectMapper.writerWithDefaultPrettyPrinter().writeValue(file.toFile(), report);
        return file;
    }
}
