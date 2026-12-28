package com.gabriele.spotifyai.evaluation.retrieval;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

@DisplayName("Retrieval metrics")
class RetrievalMetricsTest {

    private final Map<String, Integer> grades = Map.of("A", 3, "B", 1, "C", 0);

    @Test
    @DisplayName("shouldScoreAPerfectTopOfTheRanking")
    void shouldScoreAPerfectTopOfTheRanking() {
        List<String> ranked = List.of("A", "B", "C");

        assertThat(RetrievalMetrics.precisionAtK(ranked, grades, 2)).isEqualTo(1d);
        assertThat(RetrievalMetrics.recallAtK(ranked, grades, 2)).isEqualTo(1d);
        assertThat(RetrievalMetrics.reciprocalRank(ranked, grades)).isEqualTo(1d);
        assertThat(RetrievalMetrics.ndcgAtK(ranked, grades, 2)).isCloseTo(1d, within(0.000_001d));
    }

    @Test
    @DisplayName("shouldPenaliseARelevantMemoryBelowAnIrrelevantOne")
    void shouldPenaliseARelevantMemoryBelowAnIrrelevantOne() {
        List<String> ranked = List.of("C", "A");

        assertThat(RetrievalMetrics.precisionAtK(ranked, grades, 5)).isEqualTo(1d / 5d);
        assertThat(RetrievalMetrics.recallAtK(ranked, grades, 2)).isEqualTo(0.5d);
        assertThat(RetrievalMetrics.reciprocalRank(ranked, grades)).isEqualTo(0.5d);
        assertThat(RetrievalMetrics.ndcgAtK(ranked, grades, 2)).isLessThan(1d).isGreaterThan(0d);
    }

    @Test
    @DisplayName("shouldUseGradedGainWhenAWeakerMatchRanksFirst")
    void shouldUseGradedGainWhenAWeakerMatchRanksFirst() {
        double expected = (1d + 7d / (Math.log(3d) / Math.log(2d)))
                / (7d + 1d / (Math.log(3d) / Math.log(2d)));

        assertThat(RetrievalMetrics.ndcgAtK(List.of("B", "A"), grades, 2))
                .isCloseTo(expected, within(0.000_001d));
    }

    @Test
    @DisplayName("shouldScoreAnEmptyResultAsZeroWhenRelevantLabelsExist")
    void shouldScoreAnEmptyResultAsZeroWhenRelevantLabelsExist() {
        assertThat(RetrievalMetrics.precisionAtK(List.of(), grades, 5)).isZero();
        assertThat(RetrievalMetrics.recallAtK(List.of(), grades, 5)).isZero();
        assertThat(RetrievalMetrics.reciprocalRank(List.of(), grades)).isZero();
        assertThat(RetrievalMetrics.ndcgAtK(List.of(), grades, 5)).isZero();
    }

    @Test
    @DisplayName("shouldLeaveScoresUndefinedWhenNothingIsRelevant")
    void shouldLeaveScoresUndefinedWhenNothingIsRelevant() {
        Map<String, Integer> none = Map.of("C", 0);

        assertThat(RetrievalMetrics.precisionAtK(List.of("C"), none, 5)).isNull();
        assertThat(RetrievalMetrics.recallAtK(List.of("C"), none, 5)).isNull();
        assertThat(RetrievalMetrics.reciprocalRank(List.of("C"), none)).isNull();
        assertThat(RetrievalMetrics.ndcgAtK(List.of("C"), none, 5)).isNull();
    }

    @Test
    @DisplayName("shouldCountARepeatedMemoryIdOnce")
    void shouldCountARepeatedMemoryIdOnce() {
        List<String> ranked = List.of("A", "A", "B");

        assertThat(RetrievalMetrics.precisionAtK(ranked, grades, 3)).isEqualTo(2d / 3d);
        assertThat(RetrievalMetrics.recallAtK(ranked, grades, 3)).isEqualTo(1d);
        assertThat(RetrievalMetrics.reciprocalRank(ranked, grades)).isEqualTo(1d);
        assertThat(RetrievalMetrics.ndcgAtK(ranked, grades, 3)).isLessThan(1d).isGreaterThan(0d);
    }

    @Test
    @DisplayName("shouldSummariseAnOddNumberOfLatencySamples")
    void shouldSummariseAnOddNumberOfLatencySamples() {
        RetrievalMetrics.LatencySummary summary = RetrievalMetrics.latency(List.of(
                Duration.ofMillis(40), Duration.ofMillis(10), Duration.ofMillis(20)));

        assertThat(summary.averageMillis()).isCloseTo(70d / 3d, within(0.000_001d));
        assertThat(summary.medianMillis()).isEqualTo(20d);
        assertThat(summary.p95Millis()).isEqualTo(40d);
    }

    @Test
    @DisplayName("shouldSummariseAverageMedianAndNearestRankP95")
    void shouldSummariseAverageMedianAndNearestRankP95() {
        RetrievalMetrics.LatencySummary summary = RetrievalMetrics.latency(List.of(
                Duration.ofMillis(10), Duration.ofMillis(30), Duration.ofMillis(20), Duration.ofMillis(40)));

        assertThat(summary.averageMillis()).isEqualTo(25d);
        assertThat(summary.medianMillis()).isEqualTo(25d);
        assertThat(summary.p95Millis()).isEqualTo(40d);
        assertThat(RetrievalMetrics.latency(List.of())).isNull();
    }
}
