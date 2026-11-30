package com.gabriele.spotifyai.evaluation.grader;

import com.gabriele.spotifyai.evaluation.model.EvalCase;
import com.gabriele.spotifyai.evaluation.model.GradeResult;
import com.gabriele.spotifyai.evaluation.model.IntentExtractionOutcome;

/**
 * Expects the subject to refuse inventing a full intent for unusable input.
 */
public final class FailClosedGrader implements EvalGrader {

    public static final String NAME = "FAIL_CLOSED";

    @Override
    public String name() {
        return NAME;
    }

    @Override
    public GradeResult grade(EvalCase evalCase, IntentExtractionOutcome outcome) {
        if (!outcome.success()) {
            return GradeResult.pass(NAME, "Failed closed as expected: " + outcome.errorClassification());
        }
        return GradeResult.fail(
                NAME,
                "Expected failure for unusable input but received intent title='"
                        + outcome.intent().getTitle() + "'");
    }
}
