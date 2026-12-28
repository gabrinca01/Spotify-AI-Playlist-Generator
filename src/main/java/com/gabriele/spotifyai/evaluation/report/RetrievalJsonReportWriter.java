package com.gabriele.spotifyai.evaluation.report;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.gabriele.spotifyai.evaluation.retrieval.RetrievalEvalReport;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** Writes a retrieval evaluation report as JSON. */
public final class RetrievalJsonReportWriter {

    private final ObjectMapper objectMapper;

    public RetrievalJsonReportWriter() {
        this.objectMapper = new ObjectMapper()
                .registerModule(new JavaTimeModule())
                .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
                .enable(SerializationFeature.INDENT_OUTPUT);
    }

    public Path write(RetrievalEvalReport report, Path directory) throws IOException {
        Files.createDirectories(directory);
        Path file = directory.resolve("retrieval-eval-" + report.runId() + ".json");
        objectMapper.writerWithDefaultPrettyPrinter().writeValue(file.toFile(), report);
        return file;
    }
}
