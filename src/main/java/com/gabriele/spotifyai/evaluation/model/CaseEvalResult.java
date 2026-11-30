package com.gabriele.spotifyai.evaluation.model;

import java.util.List;
import java.util.Objects;

/** Aggregated result for one dataset case across repetitions. */
public record CaseEvalResult(
        String caseId,
        String prompt,
        ExpectedBehavior expectedBehavior,
        List<CaseRepetitionResult> repetitions,
        boolean passed,
        double passRateAcrossRepetitions) {

    public CaseEvalResult {
        Objects.requireNonNull(caseId, "caseId");
        Objects.requireNonNull(prompt, "prompt");
        Objects.requireNonNull(expectedBehavior, "expectedBehavior");
        repetitions = repetitions == null ? List.of() : List.copyOf(repetitions);
    }
}
