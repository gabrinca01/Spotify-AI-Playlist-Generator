package com.gabriele.spotifyai.evaluation.retrieval;

import com.gabriele.spotifyai.evaluation.report.AbstentionExperimentJsonReportWriter;
import com.gabriele.spotifyai.evaluation.report.AbstentionExperimentMarkdownReportWriter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("Abstention experiment")
class AbstentionExperimentTest {

    @TempDir
    Path directory;

    @Test
    @DisplayName("shouldKeepCalibrationValidationAndTestSeparate")
    void shouldKeepCalibrationValidationAndTestSeparate() {
        AbstentionExperimentReport report = AbstentionExperiment.run(
                dataset(), cases(), scores(), "ollama", "bge-m3", 1024,
                "bge-reranker-v2-m3", false, "abc");

        assertThat(report.strategies()).extracting(AbstentionExperimentReport.StrategyResult::strategyId)
                .contains("baseline-bge-m3", "cosine-strict-v2", "cosine-wide-v2", "rerank-no-abstention");
        assertThat(report.note()).contains("calibration only").contains("not probabilities");
        AbstentionExperimentReport.StrategyResult baseline = strategy(report, "baseline-bge-m3");
        assertThat(baseline.calibration().falseAcceptRate()).isEqualTo(1.0d);
        assertThat(baseline.validation().falseAcceptRate()).isEqualTo(1.0d);
        assertThat(baseline.test().falseAcceptRate()).isEqualTo(1.0d);
        AbstentionExperimentReport.StrategyResult strict = strategy(report, "cosine-strict-v2");
        assertThat(strict.parameters()).containsEntry("maxDistance", 0.167d);
        assertThat(strict.test().falseAcceptRate()).isEqualTo(0.0d);
    }

    @Test
    @DisplayName("shouldComputeEmbeddingMarginAsSecondMinusFirstDistance")
    void shouldComputeEmbeddingMarginAsSecondMinusFirstDistance() {
        AbstentionCaseSignals signals = AbstentionCaseSignals.from(hit("cal-hit", "calibration", 0.10d, 0.40d),
                List.of(new RerankScore("rel-cal-hit", 2.0d), new RerankScore("irr-cal-hit", 0.1d)));

        assertThat(signals.embeddingMargin()).isCloseTo(0.30d, org.assertj.core.data.Offset.offset(1e-9));
        assertThat(signals.rerankMargin()).isCloseTo(1.9d, org.assertj.core.data.Offset.offset(1e-9));
        assertThat(signals.rerankedIds()).containsExactly("rel-cal-hit", "irr-cal-hit");
    }

    @Test
    @DisplayName("shouldTreatEmptyAcceptedListsAsRejection")
    void shouldTreatEmptyAcceptedListsAsRejection() {
        List<AbstentionMetrics.Decision> decisions = List.of(
                new AbstentionMetrics.Decision("a", "calibration", true, false, List.of(), Map.of("r", 3)),
                new AbstentionMetrics.Decision("b", "calibration", false, true, List.of("x"), Map.of("x", 0)));
        AbstentionMetrics.Summary summary = AbstentionMetrics.summarize(decisions);

        assertThat(summary.falseRejectRate()).isEqualTo(1.0d);
        assertThat(summary.falseAcceptRate()).isEqualTo(1.0d);
        assertThat(summary.coverage()).isEqualTo(0.5d);
        assertThat(summary.recallAt5()).isEqualTo(0.0d);
    }

    @Test
    @DisplayName("shouldRequireIdenticalCandidateSetsAcrossStrategies")
    void shouldRequireIdenticalCandidateSetsAcrossStrategies() {
        Map<String, List<RerankScore>> scores = scores();
        scores.put("cal-hit", List.of(new RerankScore("rel-cal-hit", 3.0d)));

        AbstentionExperimentReport report = AbstentionExperiment.run(
                dataset(), cases(), scores, "ollama", "bge-m3", 1024,
                "bge-reranker-v2-m3", false, "abc");

        assertThat(report.candidateSetsMatch()).isFalse();
        assertThat(report.note()).contains("mismatched candidate set");
    }

    @Test
    @DisplayName("shouldWriteReportsWithoutPreferenceText")
    void shouldWriteReportsWithoutPreferenceText() throws Exception {
        AbstentionExperimentReport report = AbstentionExperiment.run(
                dataset(), cases(), scores(), "ollama", "bge-m3", 1024,
                "bge-reranker-v2-m3", false, "abc");

        String json = Files.readString(new AbstentionExperimentJsonReportWriter().write(report, directory));
        String markdown = Files.readString(new AbstentionExperimentMarkdownReportWriter().write(report, directory));

        assertThat(json).doesNotContain("Synthetic preference").contains("baseline-bge-m3");
        assertThat(markdown).contains("No production threshold").contains("Validation");
    }

    private static AbstentionExperimentReport.StrategyResult strategy(
            AbstentionExperimentReport report, String id) {
        return report.strategies().stream()
                .filter(row -> row.strategyId().equals(id))
                .findFirst()
                .orElseThrow();
    }

    private static RetrievalEvalDataset dataset() {
        return new RetrievalEvalDataset("Preference retrieval", "v3", "fixture", List.of(
                caseOf("cal-hit", "calibration", true),
                caseOf("cal-none", "calibration", false),
                caseOf("val-hit", "validation", true),
                caseOf("val-none", "validation", false),
                caseOf("test-hit", "test", true),
                caseOf("test-none", "test", false)));
    }

    private static RetrievalEvalCase caseOf(String id, String split, boolean relevant) {
        return new RetrievalEvalCase(id, relevant ? "paraphrase" : "unrelated", "query " + id,
                List.of(new RetrievalEvalMemory(id + "-m", "Synthetic preference " + id, relevant ? 3 : 0, "labelled")),
                split);
    }

    private static List<RetrievalCaseResult> cases() {
        return List.of(
                hit("cal-hit", "calibration", 0.10d, 0.50d),
                none("cal-none", "calibration", 0.45d),
                hit("val-hit", "validation", 0.12d, 0.55d),
                none("val-none", "validation", 0.48d),
                hit("test-hit", "test", 0.11d, 0.52d),
                none("test-none", "test", 0.47d));
    }

    private static Map<String, List<RerankScore>> scores() {
        Map<String, List<RerankScore>> scores = new LinkedHashMap<>();
        scores.put("cal-hit", List.of(new RerankScore("rel-cal-hit", 3.0d), new RerankScore("irr-cal-hit", 0.2d)));
        scores.put("cal-none", List.of(new RerankScore("none-cal-none", 0.4d)));
        scores.put("val-hit", List.of(new RerankScore("rel-val-hit", 2.5d), new RerankScore("irr-val-hit", 0.1d)));
        scores.put("val-none", List.of(new RerankScore("none-val-none", 0.3d)));
        scores.put("test-hit", List.of(new RerankScore("rel-test-hit", 2.0d), new RerankScore("irr-test-hit", 0.2d)));
        scores.put("test-none", List.of(new RerankScore("none-test-none", 0.25d)));
        return scores;
    }

    private static RetrievalCaseResult hit(String id, String split, double relevant, double irrelevant) {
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
}
