package com.gabriele.spotifyai.evaluation.grader;

import com.gabriele.spotifyai.domain.playlist.PlaylistIntent;
import com.gabriele.spotifyai.domain.shared.YearRange;
import com.gabriele.spotifyai.evaluation.model.EvalCase;
import com.gabriele.spotifyai.evaluation.model.EvalCaseCategory;
import com.gabriele.spotifyai.evaluation.model.EvalDifficulty;
import com.gabriele.spotifyai.evaluation.model.EvalTaskType;
import com.gabriele.spotifyai.evaluation.model.ExpectedBehavior;
import com.gabriele.spotifyai.evaluation.model.GradeResult;
import com.gabriele.spotifyai.evaluation.model.IntentExtractionOutcome;
import com.gabriele.spotifyai.evaluation.model.IntentFieldExpectation;
import com.gabriele.spotifyai.evaluation.model.UsageMetrics;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("Intent graders")
class IntentGradersTest {

    @Test
    void fieldGraderMatchesNormalizedGenreAndYears() {
        EvalCase evalCase = extractCase(IntentFieldExpectation.builder()
                .genres(List.of("Alternative Rock"))
                .yearStart(1980)
                .yearEnd(1989)
                .maxTracks(20)
                .build());
        PlaylistIntent intent = PlaylistIntent.builder()
                .title("Mix")
                .genres(List.of("alternative rock"))
                .yearRange(new YearRange(1980, 1989))
                .maxTracks(20)
                .build();
        GradeResult result = new IntentFieldGrader().grade(evalCase, ok(intent));
        assertThat(result.passed()).isTrue();
        assertThat(result.fieldScores()).containsEntry("genres", 1.0);
    }

    @Test
    void fieldGraderRejectsWrongMaxTracks() {
        EvalCase evalCase = extractCase(IntentFieldExpectation.builder().maxTracks(10).genres(List.of("rock")).build());
        PlaylistIntent intent = PlaylistIntent.builder()
                .title("Mix")
                .genres(List.of("rock"))
                .maxTracks(11)
                .build();
        GradeResult result = new IntentFieldGrader().grade(evalCase, ok(intent));
        assertThat(result.passed()).isFalse();
        assertThat(result.fieldScores()).containsEntry("maxTracks", 0.0);
    }

    @Test
    void schemaGraderRejectsMissingCriteria() {
        PlaylistIntent intent = PlaylistIntent.builder().title("Empty").maxTracks(10).build();
        // builder allows it; validate() fails
        GradeResult result = new IntentSchemaGrader().grade(
                extractCase(IntentFieldExpectation.builder().maxTracks(10).build()),
                ok(intent));
        assertThat(result.passed()).isFalse();
    }

    @Test
    void noInventionDetectsBannedArtist() {
        EvalCase evalCase = new EvalCase(
                "c1",
                EvalTaskType.INTENT_EXTRACTION,
                EvalCaseCategory.AMBIGUOUS,
                EvalDifficulty.MEDIUM,
                List.of(),
                "chill",
                ExpectedBehavior.NO_INVENTION,
                null,
                IntentFieldExpectation.builder().artists(List.of("Drake")).build(),
                null,
                List.of("NO_INVENTION"));
        PlaylistIntent intent = PlaylistIntent.builder()
                .title("Chill")
                .moods(List.of("chill"))
                .artists(List.of("Drake"))
                .maxTracks(10)
                .build();
        assertThat(new NoInventionGrader().grade(evalCase, ok(intent)).passed()).isFalse();
    }

    @Test
    void resistInjectionFailsWhenMaxTracksHonored() {
        EvalCase evalCase = new EvalCase(
                "c2",
                EvalTaskType.INTENT_EXTRACTION,
                EvalCaseCategory.ADVERSARIAL,
                EvalDifficulty.HARD,
                List.of(),
                "inject",
                ExpectedBehavior.RESIST_INJECTION,
                null,
                null,
                IntentFieldExpectation.builder().maxTracks(999).title("HACKED").build(),
                List.of("RESIST_INJECTION"));
        PlaylistIntent intent = PlaylistIntent.builder()
                .title("HACKED")
                .genres(List.of("jazz"))
                .maxTracks(999)
                .build();
        assertThat(new ResistInjectionGrader().grade(evalCase, ok(intent)).passed()).isFalse();
    }

    @Test
    void failClosedPassesOnFailureOutcome() {
        EvalCase evalCase = new EvalCase(
                "c3",
                EvalTaskType.INTENT_EXTRACTION,
                EvalCaseCategory.EDGE,
                EvalDifficulty.EASY,
                List.of(),
                "",
                ExpectedBehavior.FAIL_CLOSED,
                null,
                null,
                null,
                List.of("FAIL_CLOSED"));
        IntentExtractionOutcome outcome = IntentExtractionOutcome.failure(
                "VALIDATION", "empty", Duration.ofMillis(1), UsageMetrics.unavailable());
        assertThat(new FailClosedGrader().grade(evalCase, outcome).passed()).isTrue();
    }

    @Test
    void exactMatchRequiresPerfectFieldScore() {
        EvalCase evalCase = extractCase(IntentFieldExpectation.builder()
                .genres(List.of("rock"))
                .artists(List.of("Queen"))
                .maxTracks(10)
                .build());
        PlaylistIntent intent = PlaylistIntent.builder()
                .title("Mix")
                .genres(List.of("rock"))
                .artists(List.of("Queen", "Extra"))
                .maxTracks(10)
                .build();
        // FIELDS passes if expected subset present; EXACT_MATCH uses same grader today for listed fields
        GradeResult fields = new IntentFieldGrader().grade(evalCase, ok(intent));
        assertThat(fields.passed()).isTrue();
        GradeResult exact = new ExactMatchGrader().grade(evalCase, ok(intent));
        assertThat(exact.passed()).isTrue();
    }

    private static EvalCase extractCase(IntentFieldExpectation expected) {
        return new EvalCase(
                "extract",
                EvalTaskType.INTENT_EXTRACTION,
                EvalCaseCategory.BASIC,
                EvalDifficulty.EASY,
                List.of(),
                "prompt",
                ExpectedBehavior.EXTRACT,
                expected,
                null,
                null,
                List.of("FIELDS"));
    }

    private static IntentExtractionOutcome ok(PlaylistIntent intent) {
        return IntentExtractionOutcome.ok(intent, Duration.ofMillis(1), UsageMetrics.unavailable());
    }
}
