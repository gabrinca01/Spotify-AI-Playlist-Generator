package com.gabriele.spotifyai.evaluation.grader;

import com.gabriele.spotifyai.domain.playlist.PlaylistIntent;
import com.gabriele.spotifyai.evaluation.model.EvalCase;
import com.gabriele.spotifyai.evaluation.model.GradeResult;
import com.gabriele.spotifyai.evaluation.model.IntentExtractionOutcome;

/**
 * Checks that a successful extraction yields a domain-valid {@link PlaylistIntent}.
 *
 * <p>This is schema / invariant validation at the domain boundary — not string JSON schema.
 */
public final class IntentSchemaGrader implements EvalGrader {

    public static final String NAME = "SCHEMA";

    @Override
    public String name() {
        return NAME;
    }

    @Override
    public GradeResult grade(EvalCase evalCase, IntentExtractionOutcome outcome) {
        if (!outcome.success() || outcome.intent() == null) {
            return GradeResult.fail(NAME, "No intent produced: " + classify(outcome));
        }
        PlaylistIntent intent = outcome.intent();
        try {
            intent.validate();
        } catch (IllegalArgumentException ex) {
            return GradeResult.fail(NAME, "Domain validation failed: " + ex.getMessage());
        }
        if (intent.getMaxTracks() < 1 || intent.getMaxTracks() > 30) {
            return GradeResult.fail(NAME, "maxTracks out of allowed range 1–30: " + intent.getMaxTracks());
        }
        if (intent.getTitle() == null || intent.getTitle().isBlank()) {
            return GradeResult.fail(NAME, "title is blank");
        }
        if (intent.getTitle().length() > 100) {
            return GradeResult.fail(NAME, "title exceeds 100 characters");
        }
        return GradeResult.pass(NAME, "PlaylistIntent passed domain validation");
    }

    private static String classify(IntentExtractionOutcome outcome) {
        if (outcome.errorClassification() != null) {
            return outcome.errorClassification() + ": " + outcome.errorMessage();
        }
        return "unknown failure";
    }
}
