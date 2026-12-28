package com.gabriele.spotifyai.evaluation.retrieval;

import com.gabriele.spotifyai.evaluation.report.DistanceCalibrationJsonReportWriter;
import com.gabriele.spotifyai.evaluation.report.DistanceCalibrationMarkdownReportWriter;
import com.gabriele.spotifyai.evaluation.retrieval.DistanceCalibrationReport.OperatingPoint;
import com.gabriele.spotifyai.evaluation.retrieval.DistanceCalibrationReport.ThresholdPoint;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("Distance threshold calibration")
class DistanceThresholdCalibrationTest {

    @TempDir
    Path reports;

    @Test
    @DisplayName("shouldChooseCutoffsFromCalibrationAndScoreThemOnValidation")
    void shouldChooseCutoffsFromCalibrationAndScoreThemOnValidation() throws Exception {
        RetrievalEvalDataset dataset = dataset();
        List<RetrievalCaseResult> results = List.of(
                labelled("cal-hit", "calibration", 0.20d, 0.80d),
                none("cal-none", "calibration", 0.90d),
                labelled("val-hit", "validation", 0.80d, 0.70d),
                none("val-none", "validation", 0.10d));

        assertThat(DistanceThresholdCalibration.candidateThresholds(List.of(
                labelled("cal-hit", "calibration", 0.1733d, 0.80d))))
                .contains(0.1733d)
                .doesNotContain(0.1234d);

        DistanceCalibrationReport report = DistanceThresholdCalibration.calibrate(
                dataset, results, "ollama", "bge-m3", 1024, true);

        OperatingPoint strict = report.operatingPoints().stream()
                .filter(point -> point.name().equals("no-false-accept-strict"))
                .findFirst().orElseThrow();
        assertThat(strict.maxCosineDistance()).isEqualTo(0.20d);
        ThresholdPoint validation = report.validationPoints().stream()
                .filter(point -> point.maxCosineDistance() == strict.maxCosineDistance())
                .findFirst().orElseThrow();
        assertThat(validation.falseAcceptRate()).isEqualTo(1d);
        assertThat(validation.split()).isEqualTo("validation");
        assertThat(report.note()).contains("Validation scores were not used");
        assertThat(report.semanticVectors()).isTrue();
        assertThat(report.calibrationCases()).isEqualTo(2);
        assertThat(report.validationCases()).isEqualTo(2);

        String markdown = Files.readString(new DistanceCalibrationMarkdownReportWriter().write(report, reports));
        String json = Files.readString(new DistanceCalibrationJsonReportWriter().write(report, reports));
        assertThat(markdown).contains("no-false-accept-strict");
        assertThat(markdown).contains("false-accept");
        assertThat(json).contains("\"semanticVectors\" : true");
        assertThat(json).doesNotContain("I enjoy energetic music when exercising.");
    }

    @Test
    @DisplayName("shouldReportCoverageAbstentionAndFalseAcceptance")
    void shouldReportCoverageAbstentionAndFalseAcceptance() {
        RetrievalEvalDataset dataset = new RetrievalEvalDataset("Preference retrieval", "v2", "fixture", List.of(
                caseOf("near", "calibration", true),
                caseOf("far", "calibration", true),
                caseOf("slip", "calibration", false),
                caseOf("held", "calibration", false),
                caseOf("val", "validation", true)));
        List<RetrievalCaseResult> results = List.of(
                labelled("near", "calibration", 0.10d, 0.60d),
                labelled("far", "calibration", 0.90d, 1.20d),
                none("slip", "calibration", 0.10d),
                none("held", "calibration", 0.90d),
                labelled("val", "validation", 0.40d, 0.50d));

        DistanceCalibrationReport report = DistanceThresholdCalibration.calibrate(
                dataset, results, "scripted", "none", 0, false);
        ThresholdPoint at = report.calibrationSweep().stream()
                .filter(point -> point.maxCosineDistance() == 0.10d)
                .findFirst().orElseThrow();

        assertThat(at.coverage()).isEqualTo(0.50d);
        assertThat(at.abstentionRate()).isEqualTo(0.50d);
        assertThat(at.falseAcceptRate()).isEqualTo(0.50d);
        assertThat(report.semanticVectors()).isFalse();
        assertThat(report.note()).contains("not semantic-quality");
    }

    @Test
    @DisplayName("shouldNotCalibrateScriptedRankingsThatHaveNoDistance")
    void shouldNotCalibrateScriptedRankingsThatHaveNoDistance() {
        RetrievalCaseResult scripted = new RetrievalCaseResult(
                "ranked", "paraphrase", "workout", "calibration",
                List.of("a"), Map.of("a", 3),
                List.of(new RetrievedMemory("a", 3, 1, null)),
                null, null, null,
                1d, 1d, 1d, 1d, 1d, 1d, 1d, 4d, null);
        DistanceCalibrationReport report = DistanceThresholdCalibration.calibrate(
                new RetrievalEvalDataset("Preference retrieval", "v2", "fixture", List.of(
                        caseOf("ranked", "calibration", true),
                        caseOf("other", "validation", false))),
                List.of(scripted), "scripted", "none", 0, false);

        assertThat(report.calibrationSweep()).isEmpty();
        assertThat(report.operatingPoints()).isEmpty();
        assertThat(report.reliableThreshold()).isFalse();
        assertThat(report.note()).contains("were not measured");
        assertThat(report.note()).contains("not semantic-quality");
    }

    private static RetrievalEvalDataset dataset() {
        return new RetrievalEvalDataset("Preference retrieval", "v2", "fixture", List.of(
                caseOf("cal-hit", "calibration", true),
                caseOf("cal-none", "calibration", false),
                caseOf("val-hit", "validation", true),
                caseOf("val-none", "validation", false)));
    }

    private static RetrievalEvalCase caseOf(String id, String split, boolean relevant) {
        return new RetrievalEvalCase(id, relevant ? "paraphrase" : "unrelated", "query " + id,
                List.of(new RetrievalEvalMemory(id + "-m", "Synthetic preference " + id, relevant ? 3 : 0, "labelled")),
                split);
    }

    private static RetrievalCaseResult labelled(String id, String split, double relevant, double irrelevant) {
        return new RetrievalCaseResult(
                id, "paraphrase", "query " + id, split,
                List.of("rel-" + id, "irr-" + id),
                Map.of("rel-" + id, 3, "irr-" + id, 0),
                List.of(
                        new RetrievedMemory("rel-" + id, 3, 1, relevant),
                        new RetrievedMemory("irr-" + id, 0, 2, irrelevant)),
                Math.min(relevant, irrelevant), relevant, irrelevant,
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
