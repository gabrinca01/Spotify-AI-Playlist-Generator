package com.gabriele.spotifyai.evaluation.grader;

import com.gabriele.spotifyai.evaluation.model.EvalCase;
import com.gabriele.spotifyai.evaluation.model.GradeResult;
import com.gabriele.spotifyai.evaluation.model.IntentExtractionOutcome;

/**
 * Strict exact-match over all declared expected fields (no partial credit).
 *
 * <p>Delegates to {@link IntentFieldGrader} and requires score == 1.0. Useful when a case
 * must not accept "close enough" multi-field averages.
 */
public final class ExactMatchGrader implements EvalGrader {

    public static final String NAME = "EXACT_MATCH";

    private final IntentFieldGrader fieldGrader = new IntentFieldGrader();

    @Override
    public String name() {
        return NAME;
    }

    @Override
    public GradeResult grade(EvalCase evalCase, IntentExtractionOutcome outcome) {
        GradeResult fieldResult = fieldGrader.grade(evalCase, outcome);
        if (!fieldResult.passed() || fieldResult.score() < 1.0) {
            return GradeResult.fail(
                    NAME,
                    fieldResult.score(),
                    "Exact match failed: " + fieldResult.explanation(),
                    fieldResult.fieldScores());
        }
        return GradeResult.pass(NAME, 1.0, "All expected fields matched exactly", fieldResult.fieldScores());
    }
}
