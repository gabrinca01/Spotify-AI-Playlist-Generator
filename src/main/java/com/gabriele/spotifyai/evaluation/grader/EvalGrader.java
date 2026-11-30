package com.gabriele.spotifyai.evaluation.grader;

import com.gabriele.spotifyai.evaluation.model.EvalCase;
import com.gabriele.spotifyai.evaluation.model.GradeResult;
import com.gabriele.spotifyai.evaluation.model.IntentExtractionOutcome;

/** Strategy for scoring one aspect of an intent-extraction outcome. */
public interface EvalGrader {

    /** Stable name referenced from dataset {@code graders} arrays. */
    String name();

    GradeResult grade(EvalCase evalCase, IntentExtractionOutcome outcome);
}
