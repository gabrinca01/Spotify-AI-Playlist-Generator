package com.gabriele.spotifyai.evaluation.retrieval;

import com.gabriele.spotifyai.evaluation.report.RerankComparisonJsonReportWriter;
import com.gabriele.spotifyai.evaluation.report.RerankComparisonMarkdownReportWriter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

@DisplayName("Cross-encoder rerank comparison")
class RerankComparisonTest {

    @TempDir
    Path directory;

    @Test
    @DisplayName("shouldRankAHigherScoreFirst")
    void shouldRankAHigherScoreFirst() {
        List<String> ordered = RerankComparison.orderByScore(List.of(
                hit("song", 0, 1, 0.2d, 0.301d),
                hit("recipe", 3, 2, 0.4d, 2.117d)));

        assertThat(ordered).containsExactly("recipe", "song");
    }

    @Test
    @DisplayName("shouldKeepTheEarlierRetrievalRankWhenScoresAreEqual")
    void shouldKeepTheEarlierRetrievalRankWhenScoresAreEqual() {
        List<String> ordered = RerankComparison.orderByScore(List.of(
                hit("later", 1, 2, 0.2d, 1.0d),
                hit("earlier", 3, 1, 0.3d, 1.0d)));

        assertThat(ordered).containsExactly("earlier", "later");
    }

    @Test
    @DisplayName("shouldAcceptAnEmptyCandidateSet")
    void shouldAcceptAnEmptyCandidateSet() {
        RetrievalCaseResult empty = new RetrievalCaseResult(
                "empty", "unrelated", "query", "calibration",
                List.of(), Map.of(), List.of(),
                null, null, null,
                null, null, null, null, null, null, null, null, null);

        RerankComparisonReport report = RerankComparison.compare(
                List.of(empty), Map.of("empty", List.of()), "bge-reranker-v2-m3", 24, false);

        assertThat(report.candidateSetsMatch()).isTrue();
        assertThat(report.queries().get(0).rerankedIds()).isEmpty();
        assertThat(report.queries().get(0).baselineIds()).isEmpty();
    }

    @Test
    @DisplayName("shouldChooseScoreFloorsOnCalibrationAndScoreThemOnValidation")
    void shouldChooseScoreFloorsOnCalibrationAndScoreThemOnValidation() {
        RerankComparisonReport report = RerankComparison.compare(cases(), scores(), "bge-reranker-v2-m3", 20, false);

        assertThat(report.scoreOperatingPoints()).extracting(RerankComparisonReport.ScoreOperatingPoint::name)
                .contains("no-false-accept-wide", "no-false-accept-strict");
        assertThat(report.scoreOperatingPoints()).extracting(RerankComparisonReport.ScoreOperatingPoint::minimumScore)
                .contains(1.0d, 3.0d)
                .doesNotContain(2.5d, 1.2d);
        RerankComparisonReport.StrategyMetrics wideValidation = validationFloor(report, 1.0d);
        RerankComparisonReport.StrategyMetrics strictValidation = validationFloor(report, 3.0d);
        assertThat(wideValidation.falseAcceptRate()).isEqualTo(1.0d);
        assertThat(strictValidation.falseAcceptRate()).isEqualTo(0.0d);
        assertThat(strictValidation.abstentionRate()).isEqualTo(1.0d);
        assertThat(report.note()).contains("not a probability").contains("No production threshold");
        assertThat(report.note()).contains("Validation scores were not used");
    }

    @Test
    @DisplayName("shouldKeepTheSameCandidatesForBaselineAndReranking")
    void shouldKeepTheSameCandidatesForBaselineAndReranking() {
        RerankComparisonReport report = RerankComparison.compare(cases(), scores(), "bge-reranker-v2-m3", 2, false);

        assertThat(report.candidateSetsMatch()).isTrue();
        assertThat(report.note()).contains("kept all 3");
        for (RerankComparisonReport.QueryComparison query : report.queries()) {
            assertThat(query.rerankedIds()).containsExactlyInAnyOrderElementsOf(query.baselineIds());
        }
        RerankComparisonReport.StrategyMetrics baseline = strategy(report, "baseline", "calibration");
        RerankComparisonReport.StrategyMetrics rerank = strategy(report, "rerank", "calibration");
        assertThat(baseline.falseAcceptRate()).isEqualTo(1.0d);
        assertThat(rerank.falseAcceptRate()).isEqualTo(1.0d);
        assertThat(rerank.coverage()).isEqualTo(1.0d);
    }

    @Test
    @DisplayName("shouldApplyTheKnownDistanceCutoffsWithoutDroppingTheRerankSet")
    void shouldApplyTheKnownDistanceCutoffsWithoutDroppingTheRerankSet() {
        RerankComparisonReport report = RerankComparison.compare(cases(), scores(), "bge-reranker-v2-m3", 24, false);
        RerankComparisonReport.StrategyMetrics strict = strategy(report, "distance-strict", "calibration");
        RerankComparisonReport.StrategyMetrics wide = strategy(report, "distance-wide", "calibration");

        assertThat(strict.cutoff()).isEqualTo(RerankComparison.KNOWN_STRICT_DISTANCE);
        assertThat(wide.cutoff()).isEqualTo(RerankComparison.KNOWN_WIDE_DISTANCE);
        assertThat(strict.recallAt5()).isLessThan(wide.recallAt5());
        assertThat(report.queries()).allMatch(RerankComparisonReport.QueryComparison::candidateSetMatches);
    }

    @Test
    @DisplayName("shouldRefuseARerankedSetThatDropsARetrievedCandidate")
    void shouldRefuseARerankedSetThatDropsARetrievedCandidate() {
        Map<String, List<RerankScore>> scores = scores();
        scores.put("cal-hit", List.of(new RerankScore("rel-cal-hit", 3.0d)));

        RerankComparisonReport report = RerankComparison.compare(cases(), scores, "bge-reranker-v2-m3", 24, false);

        assertThat(report.candidateSetsMatch()).isFalse();
        assertThat(report.note()).contains("different candidate set");
        assertThat(report.queries()).filteredOn(query -> query.caseId().equals("cal-hit"))
                .singleElement()
                .satisfies(query -> {
                    assertThat(query.candidateSetMatches()).isFalse();
                    assertThat(query.rerankedIds()).isEmpty();
                    assertThat(query.baselineIds()).hasSize(3);
                });
    }

    @Test
    @DisplayName("shouldNotTreatANonFiniteScoreAsADroppedCandidate")
    void shouldNotTreatANonFiniteScoreAsADroppedCandidate() {
        Map<String, List<RerankScore>> scores = Map.of(
                "cal-hit", List.of(
                        new RerankScore("rel-cal-hit", Double.NaN),
                        new RerankScore("mid-cal-hit", 1.5d),
                        new RerankScore("irr-cal-hit", 0.2d)));

        RerankComparisonReport report = RerankComparison.compare(
                List.of(hitCase()), scores, "bge-reranker-v2-m3", 24, false);

        assertThat(report.candidateSetsMatch()).isFalse();
        assertThat(report.queries().get(0).baselineIds()).containsExactly("rel-cal-hit", "mid-cal-hit", "irr-cal-hit");
    }

    @Test
    @DisplayName("shouldWriteTheComparisonWithoutPreferenceText")
    void shouldWriteTheComparisonWithoutPreferenceText() throws Exception {
        RerankComparisonReport report = RerankComparison.compare(cases(), scores(), "bge-reranker-v2-m3", 24, false);

        String json = Files.readString(new RerankComparisonJsonReportWriter().write(report, directory));
        String markdown = Files.readString(new RerankComparisonMarkdownReportWriter().write(report, directory));

        assertThat(json).doesNotContain("songs that mention bread").contains("\"candidateSetsMatch\" : true");
        assertThat(markdown).contains("not a probability").contains("No production threshold");
        assertThat(report.strategies()).anyMatch(row -> "validation".equals(row.split()));
        assertThat(strategy(report, "rerank", "calibration").abstentionRate()).isEqualTo(0.0d);
        assertThat(strategy(report, "rerank", "calibration").precisionAt3()).isCloseTo(0.5d, within(0.0001d));
    }

    private static RerankComparisonReport.StrategyMetrics strategy(
            RerankComparisonReport report, String name, String split) {
        return report.strategies().stream()
                .filter(row -> row.strategy().equals(name) && row.split().equals(split))
                .findFirst()
                .orElseThrow();
    }

    private static RerankComparisonReport.StrategyMetrics validationFloor(RerankComparisonReport report, double floor) {
        return report.validationAtScorePoints().stream()
                .filter(row -> row.cutoff() != null && row.cutoff() == floor)
                .findFirst()
                .orElseThrow();
    }

    private static List<RetrievalCaseResult> cases() {
        return List.of(hitCase(), weakCase(), none("cal-none", "calibration", 0.45d),
                labelled("val-hit", "validation", 0.12d, 0.55d),
                none("val-none", "validation", 0.48d));
    }

    private static Map<String, List<RerankScore>> scores() {
        Map<String, List<RerankScore>> scores = new java.util.LinkedHashMap<>();
        scores.put("cal-hit", List.of(
                new RerankScore("rel-cal-hit", 3.0d),
                new RerankScore("mid-cal-hit", 1.5d),
                new RerankScore("irr-cal-hit", 0.2d)));
        scores.put("cal-weak", List.of(
                new RerankScore("rel-cal-weak", 1.0d),
                new RerankScore("irr-cal-weak", 0.3d)));
        scores.put("cal-none", List.of(new RerankScore("none-cal-none", 0.4d)));
        scores.put("val-hit", List.of(
                new RerankScore("rel-val-hit", 1.2d),
                new RerankScore("irr-val-hit", 0.1d)));
        scores.put("val-none", List.of(new RerankScore("none-val-none", 2.5d)));
        return scores;
    }

    private static RetrievalCaseResult hitCase() {
        return new RetrievalCaseResult(
                "cal-hit", "paraphrase", "What should I listen to while baking?", "calibration",
                List.of("rel-cal-hit", "mid-cal-hit", "irr-cal-hit"),
                Map.of("rel-cal-hit", 3, "mid-cal-hit", 2, "irr-cal-hit", 0),
                List.of(
                        new RetrievedMemory("rel-cal-hit", 3, 1, 0.10d),
                        new RetrievedMemory("mid-cal-hit", 2, 2, 0.30d),
                        new RetrievedMemory("irr-cal-hit", 0, 3, 0.50d)),
                0.10d, 0.10d, 0.50d,
                null, null, null, null, null, null, null, 10d, null);
    }

    private static RetrievalCaseResult weakCase() {
        return new RetrievalCaseResult(
                "cal-weak", "ambiguous", "Something for the evening", "calibration",
                List.of("rel-cal-weak", "irr-cal-weak"),
                Map.of("rel-cal-weak", 1, "irr-cal-weak", 0),
                List.of(
                        new RetrievedMemory("rel-cal-weak", 1, 1, 0.20d),
                        new RetrievedMemory("irr-cal-weak", 0, 2, 0.40d)),
                0.20d, 0.20d, 0.40d,
                null, null, null, null, null, null, null, 10d, null);
    }

    private static RetrievalCaseResult labelled(String id, String split, double relevant, double irrelevant) {
        return new RetrievalCaseResult(
                id, "paraphrase", "query " + id, split,
                List.of("rel-" + id, "irr-" + id),
                Map.of("rel-" + id, 3, "irr-" + id, 0),
                List.of(
                        new RetrievedMemory("rel-" + id, 3, 1, relevant),
                        new RetrievedMemory("irr-" + id, 0, 2, irrelevant)),
                relevant, relevant, irrelevant,
                null, null, null, null, null, null, null, 10d, null);
    }

    private static RetrievalCaseResult none(String id, String split, double distance) {
        return new RetrievalCaseResult(
                id, "unrelated", "query " + id, split,
                List.of("none-" + id),
                Map.of("none-" + id, 0),
                List.of(new RetrievedMemory("none-" + id, 0, 1, distance)),
                distance, null, distance,
                null, null, null, null, null, null, null, 10d, null);
    }

    private static RerankComparisonReport.HitScore hit(
            String id, int grade, int rank, double distance, double score) {
        return new RerankComparisonReport.HitScore(id, grade, rank, distance, score);
    }
}
