package com.gabriele.spotifyai.evaluation.report;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.gabriele.spotifyai.evaluation.model.EvalRunReport;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

public final class JsonEvalReportWriter {

    private final ObjectMapper objectMapper;

    public JsonEvalReportWriter() {
        this.objectMapper = new ObjectMapper()
                .registerModule(new JavaTimeModule())
                .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
                .enable(SerializationFeature.INDENT_OUTPUT);
    }

    public Path write(EvalRunReport report, Path directory) throws IOException {
        Files.createDirectories(directory);
        Path file = directory.resolve("eval-report-" + report.runId() + ".json");
        objectMapper.writerWithDefaultPrettyPrinter().writeValue(file.toFile(), report);
        return file;
    }
}
