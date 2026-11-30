package com.gabriele.spotifyai.evaluation.model;

import java.util.List;
import java.util.Objects;

/** Versioned collection of evaluation cases. */
public record EvalDataset(
        String name,
        String version,
        EvalTaskType task,
        String description,
        List<EvalCase> cases) {

    public EvalDataset {
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(version, "version");
        Objects.requireNonNull(task, "task");
        cases = cases == null ? List.of() : List.copyOf(cases);
    }

    public String datasetKey() {
        return name + "@" + version;
    }
}
