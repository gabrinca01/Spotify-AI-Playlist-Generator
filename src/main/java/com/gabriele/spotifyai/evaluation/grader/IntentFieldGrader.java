package com.gabriele.spotifyai.evaluation.grader;

import com.gabriele.spotifyai.domain.playlist.PlaylistIntent;
import com.gabriele.spotifyai.domain.shared.DurationConstraint;
import com.gabriele.spotifyai.domain.shared.YearRange;
import com.gabriele.spotifyai.evaluation.model.EvalCase;
import com.gabriele.spotifyai.evaluation.model.GradeResult;
import com.gabriele.spotifyai.evaluation.model.IntentExtractionOutcome;
import com.gabriele.spotifyai.evaluation.model.IntentFieldExpectation;
import com.gabriele.spotifyai.evaluation.support.TextNormalizer;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Field-level comparison against {@link IntentFieldExpectation}.
 *
 * <p>Only fields present in the expectation are scored. Overall score is the mean of
 * graded fields. Pass requires every graded field to match.
 */
public final class IntentFieldGrader implements EvalGrader {

    public static final String NAME = "FIELDS";

    @Override
    public String name() {
        return NAME;
    }

    @Override
    public GradeResult grade(EvalCase evalCase, IntentExtractionOutcome outcome) {
        if (!outcome.success() || outcome.intent() == null) {
            return GradeResult.fail(NAME, "Cannot grade fields without a successful intent");
        }
        IntentFieldExpectation expected = evalCase.expected();
        if (expected == null) {
            return GradeResult.fail(NAME, "Case missing expected fields for FIELDS grader");
        }
        return compare(NAME, expected, outcome.intent());
    }

    static GradeResult compare(String graderName, IntentFieldExpectation expected, PlaylistIntent actual) {
        Map<String, Double> fieldScores = new LinkedHashMap<>();
        List<String> failures = new ArrayList<>();

        gradeString(fieldScores, failures, "title", expected.title(), actual.getTitle(), false);
        gradeString(fieldScores, failures, "description", expected.description(), actual.getDescription(), false);
        gradeList(fieldScores, failures, "genres", expected.genres(), actual.getGenres(), expected.requireExactListOrder());
        gradeList(fieldScores, failures, "moods", expected.moods(), actual.getMoods(), expected.requireExactListOrder());
        gradeList(fieldScores, failures, "artists", expected.artists(), actual.getArtists(), expected.requireExactListOrder());
        gradeYears(fieldScores, failures, expected, actual.getYearRange());
        gradeDuration(fieldScores, failures, expected.durationMinutes(), actual.getDurationConstraint());
        gradeMaxTracks(fieldScores, failures, expected.maxTracks(), actual.getMaxTracks());
        gradeList(fieldScores, failures, "requiredArtists", expected.requiredArtists(),
                actual.getRequiredArtists(), expected.requireExactListOrder());
        gradeList(fieldScores, failures, "excludedArtists", expected.excludedArtists(),
                actual.getExcludedArtists(), expected.requireExactListOrder());
        gradeList(fieldScores, failures, "requiredTracks", expected.requiredTracks(),
                actual.getRequiredTracks(), expected.requireExactListOrder());
        gradeList(fieldScores, failures, "excludedTracks", expected.excludedTracks(),
                actual.getExcludedTracks(), expected.requireExactListOrder());
        gradeList(fieldScores, failures, "inspirationTracks", expected.inspirationTracks(),
                actual.getInspirationTracks(), expected.requireExactListOrder());
        gradeBoolean(fieldScores, failures, "exactTrackCount", expected.exactTrackCount(),
                actual.requiresExactTrackCount());
        gradeInteger(fieldScores, failures, "minTracks", expected.minTracks(), actual.getMinTracks());
        gradeInteger(fieldScores, failures, "maxTracksPerArtist", expected.maxTracksPerArtist(),
                actual.getMaxTracksPerArtist());
        gradeBoolean(fieldScores, failures, "avoidExplicit", expected.avoidExplicit(), actual.getAvoidExplicit());
        gradeBoolean(fieldScores, failures, "clarificationNeeded", expected.clarificationNeeded(),
                actual.isClarificationNeeded());
        gradeString(fieldScores, failures, "popularityPreference", expected.popularityPreference(),
                actual.getPopularityPreference(), false);
        gradeString(fieldScores, failures, "energy", expected.energy(), actual.getEnergy(), false);
        gradeString(fieldScores, failures, "energyProgression", expected.energyProgression(),
                actual.getEnergyProgression(), false);

        if (fieldScores.isEmpty()) {
            return GradeResult.fail(graderName, "Expectation contained no gradeable fields");
        }
        double sum = fieldScores.values().stream().mapToDouble(Double::doubleValue).sum();
        double score = sum / fieldScores.size();
        boolean passed = failures.isEmpty();
        String explanation = passed
                ? "All graded fields matched (" + fieldScores.size() + ")"
                : String.join("; ", failures);
        return passed
                ? GradeResult.pass(graderName, score, explanation, fieldScores)
                : GradeResult.fail(graderName, score, explanation, fieldScores);
    }

    private static void gradeString(
            Map<String, Double> scores,
            List<String> failures,
            String field,
            String expected,
            String actual,
            boolean requiredNonBlank) {
        if (expected == null) {
            return;
        }
        boolean ok = TextNormalizer.equalsNormalized(expected, actual == null ? "" : actual);
        scores.put(field, ok ? 1.0 : 0.0);
        if (!ok) {
            failures.add(field + ": expected '" + expected + "' but was '" + actual + "'");
        }
        if (requiredNonBlank && (actual == null || actual.isBlank())) {
            scores.put(field, 0.0);
            failures.add(field + ": blank");
        }
    }

    private static void gradeList(
            Map<String, Double> scores,
            List<String> failures,
            String field,
            List<String> expected,
            List<String> actual,
            boolean exactOrder) {
        if (expected == null || expected.isEmpty()) {
            return;
        }
        List<String> exp = TextNormalizer.normalizeAll(expected);
        List<String> act = TextNormalizer.normalizeAll(actual);
        boolean ok;
        if (exactOrder) {
            ok = exp.equals(act);
        } else {
            Set<String> expSet = TextNormalizer.normalizeSet(expected);
            Set<String> actSet = TextNormalizer.normalizeSet(actual);
            ok = actSet.containsAll(expSet);
        }
        scores.put(field, ok ? 1.0 : 0.0);
        if (!ok) {
            failures.add(field + ": expected " + exp + " but was " + act);
        }
    }

    private static void gradeYears(
            Map<String, Double> scores,
            List<String> failures,
            IntentFieldExpectation expected,
            YearRange actual) {
        if (expected.yearStart() == null && expected.yearEnd() == null) {
            return;
        }
        if (actual == null) {
            scores.put("yearRange", 0.0);
            failures.add("yearRange: expected "
                    + expected.yearStart() + "-" + expected.yearEnd() + " but was null");
            return;
        }
        boolean startOk = expected.yearStart() == null || expected.yearStart() == actual.startYear();
        boolean endOk = expected.yearEnd() == null || expected.yearEnd() == actual.endYear();
        boolean ok = startOk && endOk;
        scores.put("yearRange", ok ? 1.0 : 0.0);
        if (!ok) {
            failures.add("yearRange: expected "
                    + expected.yearStart() + "-" + expected.yearEnd()
                    + " but was " + actual.startYear() + "-" + actual.endYear());
        }
    }

    private static void gradeDuration(
            Map<String, Double> scores,
            List<String> failures,
            Integer expectedMinutes,
            DurationConstraint actual) {
        if (expectedMinutes == null) {
            return;
        }
        Integer actualMinutes = actual == null ? null : actual.minutes();
        boolean ok = expectedMinutes.equals(actualMinutes);
        scores.put("durationMinutes", ok ? 1.0 : 0.0);
        if (!ok) {
            failures.add("durationMinutes: expected " + expectedMinutes + " but was " + actualMinutes);
        }
    }

    private static void gradeBoolean(
            Map<String, Double> scores,
            List<String> failures,
            String field,
            Boolean expected,
            Boolean actual) {
        if (expected == null) {
            return;
        }
        boolean ok = expected.equals(actual);
        scores.put(field, ok ? 1.0 : 0.0);
        if (!ok) {
            failures.add(field + ": expected " + expected + " but was " + actual);
        }
    }

    private static void gradeInteger(
            Map<String, Double> scores,
            List<String> failures,
            String field,
            Integer expected,
            Integer actual) {
        if (expected == null) {
            return;
        }
        boolean ok = expected.equals(actual);
        scores.put(field, ok ? 1.0 : 0.0);
        if (!ok) {
            failures.add(field + ": expected " + expected + " but was " + actual);
        }
    }

    private static void gradeMaxTracks(
            Map<String, Double> scores,
            List<String> failures,
            Integer expected,
            int actual) {
        if (expected == null) {
            return;
        }
        boolean ok = expected == actual;
        scores.put("maxTracks", ok ? 1.0 : 0.0);
        if (!ok) {
            failures.add("maxTracks: expected " + expected + " but was " + actual);
        }
    }
}
