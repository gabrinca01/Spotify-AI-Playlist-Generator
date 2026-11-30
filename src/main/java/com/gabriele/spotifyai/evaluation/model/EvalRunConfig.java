package com.gabriele.spotifyai.evaluation.model;

import java.nio.file.Path;
import java.time.Duration;
import java.util.Objects;
import java.util.Optional;

/** Runtime knobs for an evaluation run (offline or live). */
public record EvalRunConfig(
        int repetitions,
        Duration timeout,
        int maxConcurrency,
        String promptVersion,
        String modelProvider,
        String modelId,
        Optional<Double> temperature,
        Path reportDirectory,
        boolean live) {

    public EvalRunConfig {
        if (repetitions < 1) {
            throw new IllegalArgumentException("repetitions must be >= 1");
        }
        Objects.requireNonNull(timeout, "timeout");
        if (maxConcurrency < 1) {
            throw new IllegalArgumentException("maxConcurrency must be >= 1");
        }
        promptVersion = promptVersion == null ? "v1" : promptVersion;
        modelProvider = modelProvider == null ? "unknown" : modelProvider;
        modelId = modelId == null ? "unknown" : modelId;
        temperature = temperature == null ? Optional.empty() : temperature;
        Objects.requireNonNull(reportDirectory, "reportDirectory");
    }

    public static EvalRunConfig offlineDefaults(Path reportDirectory) {
        return new EvalRunConfig(
                1,
                Duration.ofSeconds(5),
                1,
                "v1",
                "fake",
                "deterministic-fake",
                Optional.empty(),
                reportDirectory,
                false);
    }
}
