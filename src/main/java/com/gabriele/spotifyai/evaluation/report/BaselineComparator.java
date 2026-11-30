package com.gabriele.spotifyai.evaluation.report;

import com.gabriele.spotifyai.evaluation.model.EvalRunReport;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Compares a new evaluation run against a baseline metric map.
 *
 * <p>Thresholds are configuration — not magic production SLOs. Defaults are conservative for
 * offline suites; live baselines should be tuned after you have real variance data.
 */
public final class BaselineComparator {

    public record Thresholds(
            double minCasePassRate,
            double maxPassRateRegression,
            double maxInvalidOutputRate,
            double maxProviderErrorRate) {

        public static Thresholds offlineDefaults() {
            // Offline fakes should be near-perfect; any drop is a framework regression.
            return new Thresholds(1.0, 0.0, 0.0, 0.0);
        }

        public static Thresholds liveProposal() {
            // Proposal only — not a production gate until you calibrate on real runs.
            return new Thresholds(0.70, 0.05, 0.15, 0.10);
        }
    }

    public record MetricDelta(String metric, Double baseline, Double current, double delta, String status) {
    }

    public record ComparisonResult(
            boolean withinThresholds,
            List<MetricDelta> deltas,
            List<String> regressions,
            List<String> improvements,
            List<String> thresholdViolations) {
    }

    public ComparisonResult compare(
            Map<String, Double> baselineMetrics,
            EvalRunReport current,
            Thresholds thresholds) {
        Objects.requireNonNull(baselineMetrics);
        Objects.requireNonNull(current);
        Objects.requireNonNull(thresholds);

        Map<String, Double> currentMetrics = current.metrics();
        List<MetricDelta> deltas = new ArrayList<>();
        List<String> regressions = new ArrayList<>();
        List<String> improvements = new ArrayList<>();
        List<String> violations = new ArrayList<>();

        for (String key : unionKeys(baselineMetrics, currentMetrics)) {
            Double base = baselineMetrics.get(key);
            Double now = currentMetrics.get(key);
            if (base == null || now == null) {
                deltas.add(new MetricDelta(key, base, now, 0.0, "MISSING"));
                continue;
            }
            double delta = now - base;
            String status;
            if (delta < -1e-9) {
                status = "REGRESSION";
                regressions.add(key + " " + pct(base) + " → " + pct(now));
            } else if (delta > 1e-9) {
                status = "IMPROVEMENT";
                improvements.add(key + " " + pct(base) + " → " + pct(now));
            } else {
                status = "UNCHANGED";
            }
            deltas.add(new MetricDelta(key, base, now, delta, status));
        }

        double passRate = currentMetrics.getOrDefault("case_pass_rate", 0.0);
        if (passRate + 1e-9 < thresholds.minCasePassRate()) {
            violations.add("case_pass_rate " + pct(passRate)
                    + " below minimum " + pct(thresholds.minCasePassRate()));
        }
        Double baselinePass = baselineMetrics.get("case_pass_rate");
        if (baselinePass != null && baselinePass - passRate > thresholds.maxPassRateRegression() + 1e-9) {
            violations.add("case_pass_rate regressed by "
                    + pct(baselinePass - passRate)
                    + " (max allowed " + pct(thresholds.maxPassRateRegression()) + ")");
        }
        double invalid = currentMetrics.getOrDefault("invalid_output_rate", 0.0);
        if (invalid > thresholds.maxInvalidOutputRate() + 1e-9) {
            violations.add("invalid_output_rate " + pct(invalid) + " exceeds max "
                    + pct(thresholds.maxInvalidOutputRate()));
        }
        double provider = currentMetrics.getOrDefault("provider_error_rate", 0.0);
        if (provider > thresholds.maxProviderErrorRate() + 1e-9) {
            violations.add("provider_error_rate " + pct(provider) + " exceeds max "
                    + pct(thresholds.maxProviderErrorRate()));
        }

        return new ComparisonResult(violations.isEmpty(), List.copyOf(deltas),
                List.copyOf(regressions), List.copyOf(improvements), List.copyOf(violations));
    }

    private static Iterable<String> unionKeys(Map<String, Double> a, Map<String, Double> b) {
        Map<String, Boolean> keys = new LinkedHashMap<>();
        a.keySet().forEach(k -> keys.put(k, true));
        b.keySet().forEach(k -> keys.put(k, true));
        return keys.keySet();
    }

    private static String pct(double v) {
        return String.format("%.1f%%", v * 100.0);
    }
}
