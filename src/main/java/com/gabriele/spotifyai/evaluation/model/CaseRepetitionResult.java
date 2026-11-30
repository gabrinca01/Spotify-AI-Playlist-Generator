package com.gabriele.spotifyai.evaluation.model;

import java.util.List;
import java.util.Objects;

/** One execution of a case (LLMs are non-deterministic; we may repeat). */
public record CaseRepetitionResult(
        int repetitionIndex,
        IntentExtractionOutcome outcome,
        List<GradeResult> grades,
        boolean passed) {

    public CaseRepetitionResult {
        Objects.requireNonNull(outcome, "outcome");
        grades = grades == null ? List.of() : List.copyOf(grades);
    }
}
