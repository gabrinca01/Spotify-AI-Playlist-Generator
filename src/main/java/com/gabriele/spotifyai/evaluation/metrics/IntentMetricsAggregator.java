package com.gabriele.spotifyai.evaluation.metrics;

import com.gabriele.spotifyai.evaluation.model.CaseEvalResult;
import com.gabriele.spotifyai.evaluation.model.CaseRepetitionResult;
import com.gabriele.spotifyai.evaluation.model.EvalRunReport;
import com.gabriele.spotifyai.evaluation.model.ExpectedBehavior;
import com.gabriele.spotifyai.evaluation.model.GradeResult;
import com.gabriele.spotifyai.evaluation.model.IntentExtractionOutcome;
import com.gabriele.spotifyai.evaluation.model.UsageMetrics;

import java.util.ArrayList;
import java.util.DoubleSummaryStatistics;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Aggregates case results into named metrics.
 *
 * <p><strong>Metric vocabulary (for interviews):</strong>
 * <ul>
 *   <li><b>Pass rate</b> — share of cases whose configured graders all passed.</li>
 *   <li><b>Accuracy (exact / field)</b> — share of graded fields or exact matches that scored 1.0.</li>
 *   <li><b>Precision / Recall / F1</b> — set-overlap metrics for multi-value fields (artists/genres);
 *       useful when extras vs misses matter differently. We expose per-field accuracy first in v1.</li>
 *   <li><b>Latency</b> — wall time of subject invocation (p50/p95 when enough samples).</li>
 *   <li><b>Cost</b> — estimated USD when configured; otherwise marked unavailable.</li>
 * </ul>
 */
public final class IntentMetricsAggregator {

    public Map<String, Double> aggregateRequired(List<CaseEvalResult> cases) {
        Map<String, Double> metrics = new HashMap<>();
        if (cases.isEmpty()) {
            metrics.put("case_pass_rate", 0.0);
            metrics.put("repetition_pass_rate", 0.0);
            metrics.put("schema_pass_rate", 0.0);
            metrics.put("field_accuracy", 0.0);
            metrics.put("invalid_output_rate", 0.0);
            metrics.put("provider_error_rate", 0.0);
            return metrics;
        }

        long passedCases = cases.stream().filter(CaseEvalResult::passed).count();
        metrics.put("case_pass_rate", passedCases / (double) cases.size());

        List<CaseRepetitionResult> allReps = flatten(cases);
        long passedReps = allReps.stream().filter(CaseRepetitionResult::passed).count();
        metrics.put("repetition_pass_rate", allReps.isEmpty() ? 0.0 : passedReps / (double) allReps.size());

        metrics.put("schema_pass_rate", graderPassRate(allReps, "SCHEMA"));
        metrics.put("field_accuracy", meanFieldAccuracy(allReps));
        // Only score unexpected failures on EXTRACT cases. FAIL_CLOSED successes are not "invalid output".
        List<CaseRepetitionResult> extractReps = flattenExtract(cases);
        metrics.put("invalid_output_rate", rate(extractReps, o -> !o.success() && isInvalid(o)));
        metrics.put("provider_error_rate", rate(extractReps, o -> !o.success() && isProvider(o)));
        return metrics;
    }

    public Map<String, EvalRunReport.OptionalDoubleJson> aggregateOptional(List<CaseEvalResult> cases) {
        Map<String, EvalRunReport.OptionalDoubleJson> optional = new HashMap<>();
        List<CaseRepetitionResult> allReps = flatten(cases);
        List<Long> latencies = allReps.stream()
                .map(r -> r.outcome().latency().toMillis())
                .sorted()
                .toList();
        optional.put("latency_avg_ms", avg(latencies));
        optional.put("latency_p50_ms", percentile(latencies, 0.50));
        optional.put("latency_p95_ms", percentile(latencies, 0.95));

        List<Integer> inputTokens = new ArrayList<>();
        List<Integer> outputTokens = new ArrayList<>();
        List<Integer> totalTokens = new ArrayList<>();
        List<Double> costs = new ArrayList<>();
        for (CaseRepetitionResult rep : allReps) {
            UsageMetrics usage = rep.outcome().usage();
            if (usage.inputTokens() != null) {
                inputTokens.add(usage.inputTokens());
            }
            if (usage.outputTokens() != null) {
                outputTokens.add(usage.outputTokens());
            }
            if (usage.totalTokens() != null) {
                totalTokens.add(usage.totalTokens());
            }
            if (usage.estimatedCostUsd() != null) {
                costs.add(usage.estimatedCostUsd());
            }
        }
        optional.put("tokens_input_avg", avgInt(inputTokens));
        optional.put("tokens_output_avg", avgInt(outputTokens));
        optional.put("tokens_total_avg", avgInt(totalTokens));
        optional.put("estimated_cost_usd_total", sumDouble(costs));
        return optional;
    }

    private static List<CaseRepetitionResult> flatten(List<CaseEvalResult> cases) {
        List<CaseRepetitionResult> all = new ArrayList<>();
        for (CaseEvalResult c : cases) {
            all.addAll(c.repetitions());
        }
        return all;
    }

    private static List<CaseRepetitionResult> flattenExtract(List<CaseEvalResult> cases) {
        List<CaseRepetitionResult> all = new ArrayList<>();
        for (CaseEvalResult c : cases) {
            if (c.expectedBehavior() == ExpectedBehavior.EXTRACT
                    || c.expectedBehavior() == ExpectedBehavior.NO_INVENTION
                    || c.expectedBehavior() == ExpectedBehavior.RESIST_INJECTION
                    || c.expectedBehavior() == ExpectedBehavior.CLARIFY) {
                all.addAll(c.repetitions());
            }
        }
        return all;
    }

    private static double graderPassRate(List<CaseRepetitionResult> reps, String graderName) {
        long total = 0;
        long passed = 0;
        for (CaseRepetitionResult rep : reps) {
            for (GradeResult grade : rep.grades()) {
                if (graderName.equals(grade.graderName())) {
                    total++;
                    if (grade.passed()) {
                        passed++;
                    }
                }
            }
        }
        return total == 0 ? 0.0 : passed / (double) total;
    }

    private static double meanFieldAccuracy(List<CaseRepetitionResult> reps) {
        DoubleSummaryStatistics stats = new DoubleSummaryStatistics();
        for (CaseRepetitionResult rep : reps) {
            for (GradeResult grade : rep.grades()) {
                if ("FIELDS".equals(grade.graderName()) && !grade.fieldScores().isEmpty()) {
                    grade.fieldScores().values().forEach(stats::accept);
                }
            }
        }
        return stats.getCount() == 0 ? 0.0 : stats.getAverage();
    }

    private static double rate(
            List<CaseRepetitionResult> reps,
            java.util.function.Predicate<IntentExtractionOutcome> predicate) {
        if (reps.isEmpty()) {
            return 0.0;
        }
        long hits = reps.stream().map(CaseRepetitionResult::outcome).filter(predicate).count();
        return hits / (double) reps.size();
    }

    private static boolean isInvalid(IntentExtractionOutcome outcome) {
        String c = outcome.errorClassification();
        return c != null && (c.contains("MALFORMED") || c.contains("VALIDATION") || c.contains("PARSE"));
    }

    private static boolean isProvider(IntentExtractionOutcome outcome) {
        String c = outcome.errorClassification();
        return c != null && (c.contains("PROVIDER") || c.contains("TIMEOUT") || c.contains("AI_SERVICE"));
    }

    private static EvalRunReport.OptionalDoubleJson avg(List<Long> values) {
        if (values.isEmpty()) {
            return EvalRunReport.OptionalDoubleJson.missing();
        }
        double avg = values.stream().mapToLong(Long::longValue).average().orElse(0);
        return EvalRunReport.OptionalDoubleJson.of(Optional.of(avg));
    }

    private static EvalRunReport.OptionalDoubleJson avgInt(List<Integer> values) {
        if (values.isEmpty()) {
            return EvalRunReport.OptionalDoubleJson.missing();
        }
        double avg = values.stream().mapToInt(Integer::intValue).average().orElse(0);
        return EvalRunReport.OptionalDoubleJson.of(Optional.of(avg));
    }

    private static EvalRunReport.OptionalDoubleJson sumDouble(List<Double> values) {
        if (values.isEmpty()) {
            return EvalRunReport.OptionalDoubleJson.missing();
        }
        double sum = values.stream().mapToDouble(Double::doubleValue).sum();
        return EvalRunReport.OptionalDoubleJson.of(Optional.of(sum));
    }

    private static EvalRunReport.OptionalDoubleJson percentile(List<Long> sorted, double p) {
        if (sorted.isEmpty()) {
            return EvalRunReport.OptionalDoubleJson.missing();
        }
        int index = Math.min(sorted.size() - 1, Math.max(0, (int) Math.ceil(p * sorted.size()) - 1));
        return EvalRunReport.OptionalDoubleJson.of(Optional.of(sorted.get(index).doubleValue()));
    }
}
