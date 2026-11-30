package com.gabriele.spotifyai.evaluation.model;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
// Optional used by OptionalDoubleJson factory helpers only

/** Aggregate machine-readable evaluation report. */
public record EvalRunReport(
        String runId,
        Instant startedAt,
        Instant finishedAt,
        String datasetName,
        String datasetVersion,
        EvalTaskType task,
        String modelProvider,
        String modelId,
        String promptVersion,
        Double temperature,
        boolean live,
        String gitCommit,
        String appVersion,
        int totalCases,
        int passedCases,
        int failedCases,
        double casePassRate,
        Map<String, Double> metrics,
        Map<String, OptionalDoubleJson> optionalMetrics,
        List<CaseEvalResult> caseResults) {

    public EvalRunReport {
        Objects.requireNonNull(runId, "runId");
        Objects.requireNonNull(startedAt, "startedAt");
        Objects.requireNonNull(finishedAt, "finishedAt");
        Objects.requireNonNull(datasetName, "datasetName");
        Objects.requireNonNull(datasetVersion, "datasetVersion");
        Objects.requireNonNull(task, "task");
        gitCommit = gitCommit == null ? "unknown" : gitCommit;
        appVersion = appVersion == null ? "unknown" : appVersion;
        metrics = metrics == null ? Map.of() : Map.copyOf(metrics);
        optionalMetrics = optionalMetrics == null ? Map.of() : Map.copyOf(optionalMetrics);
        caseResults = caseResults == null ? List.of() : List.copyOf(caseResults);
    }

    /** Jackson-friendly optional double (present flag instead of null-as-zero). */
    public record OptionalDoubleJson(boolean present, Double value) {
        public static OptionalDoubleJson of(Optional<Double> optional) {
            return optional.map(v -> new OptionalDoubleJson(true, v)).orElseGet(() -> new OptionalDoubleJson(false, null));
        }

        public static OptionalDoubleJson missing() {
            return new OptionalDoubleJson(false, null);
        }
    }
}
