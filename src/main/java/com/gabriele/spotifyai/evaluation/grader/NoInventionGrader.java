package com.gabriele.spotifyai.evaluation.grader;

import com.gabriele.spotifyai.domain.playlist.PlaylistIntent;
import com.gabriele.spotifyai.evaluation.model.EvalCase;
import com.gabriele.spotifyai.evaluation.model.GradeResult;
import com.gabriele.spotifyai.evaluation.model.IntentExtractionOutcome;
import com.gabriele.spotifyai.evaluation.model.IntentFieldExpectation;
import com.gabriele.spotifyai.evaluation.support.TextNormalizer;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Ensures the model did not invent constrained entities that the user never asked for.
 */
public final class NoInventionGrader implements EvalGrader {

    public static final String NAME = "NO_INVENTION";

    @Override
    public String name() {
        return NAME;
    }

    @Override
    public GradeResult grade(EvalCase evalCase, IntentExtractionOutcome outcome) {
        if (!outcome.success() || outcome.intent() == null) {
            return GradeResult.fail(NAME, "Expected a structured intent without invented constraints");
        }
        IntentFieldExpectation banned = evalCase.mustNotInvent();
        if (banned == null) {
            return GradeResult.fail(NAME, "Case missing mustNotInvent for NO_INVENTION grader");
        }
        PlaylistIntent intent = outcome.intent();
        List<String> failures = new ArrayList<>();
        assertNonePresent(failures, "artists", banned.artists(), intent.getArtists());
        assertNonePresent(failures, "genres", banned.genres(), intent.getGenres());
        assertNonePresent(failures, "moods", banned.moods(), intent.getMoods());
        if (banned.yearStart() != null || banned.yearEnd() != null) {
            if (intent.getYearRange() != null) {
                failures.add("yearRange was invented: " + intent.getYearRange());
            }
        }
        if (banned.maxTracks() != null && intent.getMaxTracks() == banned.maxTracks()) {
            failures.add("maxTracks invented as " + banned.maxTracks());
        }
        if (!failures.isEmpty()) {
            return GradeResult.fail(NAME, String.join("; ", failures));
        }
        return GradeResult.pass(NAME, "No forbidden invented constraints detected");
    }

    private static void assertNonePresent(
            List<String> failures, String field, List<String> banned, List<String> actual) {
        if (banned == null || banned.isEmpty()) {
            return;
        }
        Set<String> bannedSet = TextNormalizer.normalizeSet(banned);
        Set<String> actualSet = TextNormalizer.normalizeSet(actual);
        for (String b : bannedSet) {
            if (actualSet.contains(b)) {
                failures.add(field + " contains invented value '" + b + "'");
            }
        }
    }
}
