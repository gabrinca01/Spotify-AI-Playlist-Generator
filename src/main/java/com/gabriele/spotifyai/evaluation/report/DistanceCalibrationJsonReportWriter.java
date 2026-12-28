package com.gabriele.spotifyai.evaluation.report;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.gabriele.spotifyai.evaluation.retrieval.DistanceCalibrationReport;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** Writes a distance-calibration report as JSON. */
public final class DistanceCalibrationJsonReportWriter {

    private final ObjectMapper objectMapper;

    public DistanceCalibrationJsonReportWriter() {
        this.objectMapper = new ObjectMapper()
                .registerModule(new JavaTimeModule())
                .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
                .enable(SerializationFeature.INDENT_OUTPUT);
    }

    public Path write(DistanceCalibrationReport report, Path directory) throws IOException {
        Files.createDirectories(directory);
        Path file = directory.resolve("distance-calibration-" + report.datasetVersion() + ".json");
        objectMapper.writerWithDefaultPrettyPrinter().writeValue(file.toFile(), report);
        return file;
    }
}
