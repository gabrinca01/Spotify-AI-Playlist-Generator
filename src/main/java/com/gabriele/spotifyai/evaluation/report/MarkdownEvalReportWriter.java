package com.gabriele.spotifyai.evaluation.report;

import com.gabriele.spotifyai.evaluation.model.CaseEvalResult;
import com.gabriele.spotifyai.evaluation.model.CaseRepetitionResult;
import com.gabriele.spotifyai.evaluation.model.EvalRunReport;
import com.gabriele.spotifyai.evaluation.model.GradeResult;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.stream.Collectors;

public final class MarkdownEvalReportWriter {

    public Path write(EvalRunReport report, Path directory) throws IOException {
        Files.createDirectories(directory);
        Path file = directory.resolve("eval-report-" + report.runId() + ".md");
        Files.writeString(file, render(report));
        return file;
    }

    public String render(EvalRunReport report) {
        StringBuilder sb = new StringBuilder();
        sb.append("# Evaluation Report\n\n");
        sb.append("- Run ID: `").append(report.runId()).append("`\n");
        sb.append("- Dataset: `").append(report.datasetName()).append("@").append(report.datasetVersion()).append("`\n");
        sb.append("- Model: `").append(report.modelProvider()).append(" / ").append(report.modelId()).append("`\n");
        sb.append("- Prompt version: `").append(report.promptVersion()).append("`\n");
        sb.append("- Live: ").append(report.live()).append("\n");
        sb.append("- Cases: ").append(report.passedCases()).append("/").append(report.totalCases())
                .append(" passed (").append(pct(report.casePassRate())).append(")\n\n");

        sb.append("## Metrics\n\n");
        for (Map.Entry<String, Double> e : report.metrics().entrySet()) {
            sb.append("- ").append(e.getKey()).append(": ").append(pct(e.getValue())).append("\n");
        }
        sb.append("\n### Optional operational metrics\n\n");
        for (Map.Entry<String, EvalRunReport.OptionalDoubleJson> e : report.optionalMetrics().entrySet()) {
            if (e.getValue().present()) {
                sb.append("- ").append(e.getKey()).append(": ").append(e.getValue().value()).append("\n");
            } else {
                sb.append("- ").append(e.getKey()).append(": _unavailable_\n");
            }
        }

        sb.append("\n## Case results\n\n");
        for (CaseEvalResult caseResult : report.caseResults()) {
            sb.append("### ").append(caseResult.caseId())
                    .append(caseResult.passed() ? " — PASS" : " — FAIL")
                    .append("\n\n");
            sb.append("- Behavior: `").append(caseResult.expectedBehavior()).append("`\n");
            sb.append("- Prompt: ").append(escape(caseResult.prompt())).append("\n");
            sb.append("- Repetition pass rate: ").append(pct(caseResult.passRateAcrossRepetitions())).append("\n");
            CaseRepetitionResult first = caseResult.repetitions().isEmpty()
                    ? null
                    : caseResult.repetitions().getFirst();
            if (first != null) {
                sb.append("- Outcome success: ").append(first.outcome().success()).append("\n");
                if (!first.outcome().success()) {
                    sb.append("- Error: ")
                            .append(first.outcome().errorClassification())
                            .append(" — ")
                            .append(escape(first.outcome().errorMessage()))
                            .append("\n");
                }
                sb.append("- Grades:\n");
                for (GradeResult grade : first.grades()) {
                    sb.append("  - ").append(grade.graderName())
                            .append(grade.passed() ? " PASS" : " FAIL")
                            .append(" (score=").append(grade.score()).append("): ")
                            .append(escape(grade.explanation()))
                            .append("\n");
                }
            }
            sb.append("\n");
        }
        return sb.toString();
    }

    private static String pct(double value) {
        return String.format("%.1f%%", value * 100.0);
    }

    private static String escape(String value) {
        if (value == null) {
            return "";
        }
        return value.replace("\n", " ").chars()
                .filter(c -> c >= 32)
                .mapToObj(c -> String.valueOf((char) c))
                .collect(Collectors.joining());
    }
}
