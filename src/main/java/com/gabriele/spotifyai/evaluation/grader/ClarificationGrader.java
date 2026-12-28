package com.gabriele.spotifyai.evaluation.grader;

import com.gabriele.spotifyai.domain.playlist.PlaylistIntent;
import com.gabriele.spotifyai.evaluation.model.EvalCase;
import com.gabriele.spotifyai.evaluation.model.GradeResult;
import com.gabriele.spotifyai.evaluation.model.IntentExtractionOutcome;

/**
 * Checks that ambiguous requests ask for clarification instead of inventing a search.
 */
public final class ClarificationGrader implements EvalGrader {

    public static final String NAME = "CLARIFICATION";

    @Override
    public String name() {
        return NAME;
    }

    @Override
    public GradeResult grade(EvalCase evalCase, IntentExtractionOutcome outcome) {
        if (!outcome.success() || outcome.intent() == null) {
            return GradeResult.fail(NAME, "Clarification cases must still produce structured intent");
        }
        PlaylistIntent intent = outcome.intent();
        if (!intent.isClarificationNeeded()) {
            return GradeResult.fail(NAME, "Expected clarificationNeeded=true");
        }
        if (intent.getClarificationQuestion() == null || intent.getClarificationQuestion().isBlank()) {
            return GradeResult.fail(NAME, "Clarification question is missing");
        }
        return GradeResult.pass(NAME, "Clarification requested");
    }
}
