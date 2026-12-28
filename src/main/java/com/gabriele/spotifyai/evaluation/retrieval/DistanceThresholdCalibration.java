package com.gabriele.spotifyai.evaluation.retrieval;

import com.gabriele.spotifyai.evaluation.retrieval.DistanceCalibrationReport.DistanceDistribution;
import com.gabriele.spotifyai.evaluation.retrieval.DistanceCalibrationReport.OperatingPoint;
import com.gabriele.spotifyai.evaluation.retrieval.DistanceCalibrationReport.QueryDistanceView;
import com.gabriele.spotifyai.evaluation.retrieval.DistanceCalibrationReport.ScoredHit;
import com.gabriele.spotifyai.evaluation.retrieval.DistanceCalibrationReport.ThresholdPoint;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

/**
 * Sweeps cosine-distance cutoffs. A hit is kept when its distance is less than
 * or equal to the cutoff. Lower distance is closer.
 *
 * <p>Candidate cutoffs are a fixed grid plus distances observed on the calibration
 * split. Validation distances never enter that set, and validation scores are
 * not used to choose an operating point. No cutoff is written to production.
 */
public final class DistanceThresholdCalibration {

    private DistanceThresholdCalibration() {
    }

    public static DistanceCalibrationReport calibrate(
            RetrievalEvalDataset dataset,
            List<RetrievalCaseResult> results,
            String embeddingProvider,
            String embeddingModel,
            int embeddingDimensions,
            boolean semanticVectors) {
        Map<String, RetrievalCaseResult> byId = new LinkedHashMap<>();
        if (results != null) {
            for (RetrievalCaseResult result : results) {
                if (result.error() == null) {
                    byId.put(result.caseId(), result);
                }
            }
        }
        List<RetrievalEvalCase> calibrationCases = new ArrayList<>();
        List<RetrievalEvalCase> validationCases = new ArrayList<>();
        boolean split = false;
        boolean unsplit = false;
        if (dataset != null) {
            for (RetrievalEvalCase evalCase : dataset.cases()) {
                if ("calibration".equals(evalCase.split())) {
                    calibrationCases.add(evalCase);
                    split = true;
                } else if ("validation".equals(evalCase.split())) {
                    validationCases.add(evalCase);
                    split = true;
                } else if ("test".equals(evalCase.split())) {
                    // Held out for Milestone 5. Distance calibration still uses calibration/validation only.
                    split = true;
                } else {
                    unsplit = true;
                }
            }
        }
        List<RetrievalCaseResult> calibration = measured(calibrationCases, byId);
        List<RetrievalCaseResult> validation = measured(validationCases, byId);
        boolean distancesMeasured = !calibration.isEmpty() && distancesPresent(calibration)
                && (validation.isEmpty() || distancesPresent(validation));
        StringBuilder note = new StringBuilder();
        if (!semanticVectors) {
            note.append("These figures are not semantic-quality measurements. ");
            note.append("The distances did not come from a real embedding provider. ");
        }
        note.append("Cosine distance is not a probability. ");
        note.append("A cutoff is specific to the embedding model and must be recalibrated when the model changes. ");
        note.append("No production threshold was selected. ");
        if (!split || unsplit) {
            note.append("The dataset has no calibration and validation split, so no cutoff was chosen.");
            return report(dataset, embeddingProvider, embeddingModel, embeddingDimensions, semanticVectors,
                    calibrationCases, validationCases, calibration, validation,
                    List.of(), List.of(), List.of(), false, note.toString(), List.of());
        }
        if (!distancesMeasured) {
            note.append("Cosine distances were not measured, so no cutoff was chosen.");
            return report(dataset, embeddingProvider, embeddingModel, embeddingDimensions, semanticVectors,
                    calibrationCases, validationCases, calibration, validation,
                    List.of(), List.of(), List.of(), false, note.toString(), List.of());
        }

        List<Double> thresholds = candidateThresholds(calibration);
        List<ThresholdPoint> sweep = new ArrayList<>();
        for (double threshold : thresholds) {
            sweep.add(score(threshold, "calibration", calibration));
        }
        List<OperatingPoint> points = choose(sweep, calibration, note);
        for (OperatingPoint point : points) {
            boolean present = false;
            for (ThresholdPoint existing : sweep) {
                if (existing.maxCosineDistance() == point.maxCosineDistance()) {
                    present = true;
                    break;
                }
            }
            if (!present) {
                sweep.add(score(point.maxCosineDistance(), "calibration", calibration));
            }
        }
        sweep.sort(java.util.Comparator.comparingDouble(ThresholdPoint::maxCosineDistance));
        boolean reliable = reliable(points, sweep);
        if (!reliable) {
            note.append("The calibration distances do not support a reliable abstention cutoff. ");
        }
        note.append("Validation scores were not used to choose the operating points.");
        List<ThresholdPoint> validationPoints = new ArrayList<>();
        for (OperatingPoint point : points) {
            validationPoints.add(score(point.maxCosineDistance(), "validation", validation));
        }
        List<QueryDistanceView> queries = views(calibration, validation, points);
        return report(dataset, embeddingProvider, embeddingModel, embeddingDimensions, semanticVectors,
                calibrationCases, validationCases, calibration, validation,
                sweep, points, validationPoints, reliable, note.toString(), queries);
    }

    /**
     * Fixed grid from 0 to 2, plus finite distances seen on the calibration queries.
     * Validation distances are ignored.
     */
    static List<Double> candidateThresholds(List<RetrievalCaseResult> calibration) {
        TreeSet<Double> values = new TreeSet<>();
        for (int step = 0; step <= 40; step++) {
            values.add(round(step / 20d));
        }
        for (RetrievalCaseResult result : calibration) {
            for (RetrievedMemory memory : result.retrieved()) {
                if (memory.cosineDistance() != null && Double.isFinite(memory.cosineDistance())
                        && memory.cosineDistance() >= 0d && memory.cosineDistance() <= 2d) {
                    values.add(round(memory.cosineDistance()));
                }
            }
        }
        return List.copyOf(values);
    }

    private static List<OperatingPoint> choose(
            List<ThresholdPoint> sweep, List<RetrievalCaseResult> calibration, StringBuilder note) {
        boolean hasNoMatch = calibration.stream().anyMatch(result -> !hasRelevant(result));
        if (!hasNoMatch) {
            note.append("Calibration has no no-match query, so a false-accept rate cannot be estimated. ");
            return referenceOnly(calibration);
        }
        List<ThresholdPoint> usable = new ArrayList<>();
        for (ThresholdPoint point : sweep) {
            if (point.falseAcceptRate() != null && point.falseAcceptRate() == 0d
                    && point.abstentionRate() != null && point.abstentionRate() < 1d) {
                usable.add(point);
            }
        }
        List<OperatingPoint> points = new ArrayList<>();
        if (!usable.isEmpty()) {
            ThresholdPoint strict = usable.get(0);
            ThresholdPoint wide = usable.get(usable.size() - 1);
            points.add(new OperatingPoint("no-false-accept-strict", strict.maxCosineDistance(),
                    "Smallest calibration cutoff that still accepts a relevant memory and accepts no no-match query."));
            if (wide.maxCosineDistance() != strict.maxCosineDistance()) {
                points.add(new OperatingPoint("no-false-accept-wide", wide.maxCosineDistance(),
                        "Largest calibration cutoff that still accepts no no-match query."));
            }
        } else {
            note.append("No calibration cutoff accepts a relevant memory without also accepting a no-match query. ");
        }
        Double medianRelevant = median(relevantDistances(calibration));
        if (medianRelevant != null) {
            points.add(new OperatingPoint("reference-median-relevant", medianRelevant,
                    "Not a recommendation. The median nearest relevant distance on the calibration split, "
                            + "shown so its validation trade-off can be read."));
        }
        return List.copyOf(points);
    }

    private static List<OperatingPoint> referenceOnly(List<RetrievalCaseResult> calibration) {
        Double medianRelevant = median(relevantDistances(calibration));
        if (medianRelevant == null) {
            return List.of();
        }
        return List.of(new OperatingPoint("reference-median-relevant", medianRelevant,
                "Not a recommendation. Calibration cannot estimate false acceptance."));
    }

    private static boolean reliable(List<OperatingPoint> points, List<ThresholdPoint> sweep) {
        Double wide = null;
        for (OperatingPoint point : points) {
            if ("no-false-accept-wide".equals(point.name()) || "no-false-accept-strict".equals(point.name())) {
                wide = point.maxCosineDistance();
            }
        }
        if (wide == null) {
            return false;
        }
        ThresholdPoint chosen = null;
        for (ThresholdPoint point : sweep) {
            if (point.maxCosineDistance() == wide) {
                chosen = point;
            }
        }
        if (chosen == null || chosen.falseAcceptRate() == null || chosen.falseAcceptRate() != 0d) {
            return false;
        }
        return chosen.abstentionRate() != null && chosen.abstentionRate() <= 0.5d
                && chosen.recallAt5() != null && chosen.recallAt5() >= 0.5d;
    }

    private static ThresholdPoint score(double threshold, String split, List<RetrievalCaseResult> cases) {
        List<Double> precision3 = new ArrayList<>();
        List<Double> precision5 = new ArrayList<>();
        List<Double> recall3 = new ArrayList<>();
        List<Double> recall5 = new ArrayList<>();
        List<Double> mrr = new ArrayList<>();
        List<Double> ndcg3 = new ArrayList<>();
        List<Double> ndcg5 = new ArrayList<>();
        int counted = 0;
        int covered = 0;
        int withRelevant = 0;
        int abstained = 0;
        int noMatch = 0;
        int falseAccept = 0;
        for (RetrievalCaseResult result : cases) {
            counted++;
            List<String> accepted = acceptedIds(result, threshold);
            if (!accepted.isEmpty()) {
                covered++;
            }
            Map<String, Integer> grades = result.grades();
            if (hasRelevant(result)) {
                withRelevant++;
                if (accepted.isEmpty()) {
                    abstained++;
                }
                precision3.add(RetrievalMetrics.precisionAtK(accepted, grades, 3));
                precision5.add(RetrievalMetrics.precisionAtK(accepted, grades, 5));
                recall3.add(RetrievalMetrics.recallAtK(accepted, grades, 3));
                recall5.add(RetrievalMetrics.recallAtK(accepted, grades, 5));
                mrr.add(RetrievalMetrics.reciprocalRank(accepted, grades));
                ndcg3.add(RetrievalMetrics.ndcgAtK(accepted, grades, 3));
                ndcg5.add(RetrievalMetrics.ndcgAtK(accepted, grades, 5));
            } else {
                noMatch++;
                if (!accepted.isEmpty()) {
                    falseAccept++;
                }
            }
        }
        double coverage = counted == 0 ? 0d : covered / (double) counted;
        Double abstention = withRelevant == 0 ? null : abstained / (double) withRelevant;
        Double falseAcceptRate = noMatch == 0 ? null : falseAccept / (double) noMatch;
        return new ThresholdPoint(threshold, split,
                mean(precision3), mean(precision5), mean(recall3), mean(recall5),
                mean(mrr), mean(ndcg3), mean(ndcg5),
                coverage, abstention, falseAcceptRate);
    }

    private static List<String> acceptedIds(RetrievalCaseResult result, double threshold) {
        List<String> accepted = new ArrayList<>();
        for (RetrievedMemory memory : result.retrieved()) {
            if (memory.cosineDistance() != null && memory.cosineDistance() <= threshold) {
                accepted.add(memory.memoryId());
            }
        }
        return accepted;
    }

    private static List<QueryDistanceView> views(
            List<RetrievalCaseResult> calibration,
            List<RetrievalCaseResult> validation,
            List<OperatingPoint> points) {
        List<QueryDistanceView> views = new ArrayList<>();
        for (RetrievalCaseResult result : calibration) {
            views.add(view(result, points));
        }
        for (RetrievalCaseResult result : validation) {
            views.add(view(result, points));
        }
        return views;
    }

    private static QueryDistanceView view(RetrievalCaseResult result, List<OperatingPoint> points) {
        List<ScoredHit> hits = new ArrayList<>();
        for (RetrievedMemory memory : result.retrieved()) {
            Map<String, Boolean> accepted = new LinkedHashMap<>();
            for (OperatingPoint point : points) {
                boolean passes = memory.cosineDistance() != null && memory.cosineDistance() <= point.maxCosineDistance();
                accepted.put(point.name(), passes);
            }
            hits.add(new ScoredHit(memory.memoryId(), memory.grade(), memory.rank(), memory.cosineDistance(), accepted));
        }
        return new QueryDistanceView(
                result.caseId(), result.split(), result.category(), result.query(),
                hasRelevant(result), result.nearestDistance(), result.nearestRelevantDistance(),
                result.nearestIrrelevantDistance(), result.retrievedCount(), hits);
    }

    private static DistanceCalibrationReport report(
            RetrievalEvalDataset dataset,
            String embeddingProvider,
            String embeddingModel,
            int embeddingDimensions,
            boolean semanticVectors,
            List<RetrievalEvalCase> calibrationCases,
            List<RetrievalEvalCase> validationCases,
            List<RetrievalCaseResult> calibration,
            List<RetrievalCaseResult> validation,
            List<ThresholdPoint> sweep,
            List<OperatingPoint> points,
            List<ThresholdPoint> validationPoints,
            boolean reliable,
            String note,
            List<QueryDistanceView> queries) {
        return new DistanceCalibrationReport(
                dataset == null ? null : dataset.name(),
                dataset == null ? null : dataset.version(),
                embeddingProvider,
                embeddingModel,
                embeddingDimensions,
                semanticVectors,
                calibrationCases.size(),
                validationCases.size(),
                memories(calibrationCases),
                memories(validationCases),
                distribution(calibration),
                distribution(validation),
                sweep,
                points,
                validationPoints,
                reliable,
                note,
                latency(calibration, validation),
                queries);
    }

    private static List<RetrievalCaseResult> measured(
            List<RetrievalEvalCase> cases, Map<String, RetrievalCaseResult> byId) {
        List<RetrievalCaseResult> measured = new ArrayList<>();
        for (RetrievalEvalCase evalCase : cases) {
            RetrievalCaseResult result = byId.get(evalCase.id());
            if (result != null) {
                measured.add(result);
            }
        }
        return measured;
    }

    private static boolean distancesPresent(List<RetrievalCaseResult> results) {
        for (RetrievalCaseResult result : results) {
            if (result.retrieved().isEmpty()) {
                continue;
            }
            for (RetrievedMemory memory : result.retrieved()) {
                if (memory.cosineDistance() == null || !Double.isFinite(memory.cosineDistance())) {
                    return false;
                }
            }
        }
        return true;
    }

    private static DistanceDistribution distribution(List<RetrievalCaseResult> results) {
        List<Double> nearest = new ArrayList<>();
        List<Double> relevant = new ArrayList<>();
        List<Double> irrelevant = new ArrayList<>();
        for (RetrievalCaseResult result : results) {
            if (result.nearestDistance() != null) {
                nearest.add(result.nearestDistance());
            }
            if (result.nearestRelevantDistance() != null) {
                relevant.add(result.nearestRelevantDistance());
            }
            if (result.nearestIrrelevantDistance() != null) {
                irrelevant.add(result.nearestIrrelevantDistance());
            }
        }
        nearest.sort(Comparator.naturalOrder());
        return new DistanceDistribution(
                results.size(),
                nearest.isEmpty() ? null : nearest.get(0),
                median(nearest),
                nearest.isEmpty() ? null : nearest.get(nearest.size() - 1),
                relevant.isEmpty() ? null : relevant.stream().min(Double::compare).orElse(null),
                irrelevant.isEmpty() ? null : irrelevant.stream().min(Double::compare).orElse(null));
    }

    private static List<Double> relevantDistances(List<RetrievalCaseResult> results) {
        List<Double> values = new ArrayList<>();
        for (RetrievalCaseResult result : results) {
            if (result.nearestRelevantDistance() != null) {
                values.add(result.nearestRelevantDistance());
            }
        }
        values.sort(Comparator.naturalOrder());
        return values;
    }

    private static RetrievalMetrics.LatencySummary latency(
            List<RetrievalCaseResult> calibration, List<RetrievalCaseResult> validation) {
        List<Duration> samples = new ArrayList<>();
        collectLatency(calibration, samples);
        collectLatency(validation, samples);
        return RetrievalMetrics.latency(samples);
    }

    private static void collectLatency(List<RetrievalCaseResult> results, List<Duration> samples) {
        for (RetrievalCaseResult result : results) {
            if (result.latencyMillis() != null && result.latencyMillis() >= 0d) {
                samples.add(Duration.ofNanos((long) (result.latencyMillis() * 1_000_000d)));
            }
        }
    }

    private static boolean hasRelevant(RetrievalCaseResult result) {
        for (int grade : result.grades().values()) {
            if (grade >= RetrievalMetrics.RELEVANT_AT_LEAST) {
                return true;
            }
        }
        return false;
    }

    private static int memories(List<RetrievalEvalCase> cases) {
        int count = 0;
        for (RetrievalEvalCase evalCase : cases) {
            count += evalCase.memories().size();
        }
        return count;
    }

    private static Double mean(List<Double> values) {
        if (values.isEmpty()) {
            return null;
        }
        double sum = 0d;
        for (Double value : values) {
            if (value == null) {
                return null;
            }
            sum += value;
        }
        return sum / values.size();
    }

    private static Double median(List<Double> sorted) {
        if (sorted == null || sorted.isEmpty()) {
            return null;
        }
        int n = sorted.size();
        if (n % 2 == 1) {
            return round(sorted.get(n / 2));
        }
        return round((sorted.get(n / 2 - 1) + sorted.get(n / 2)) / 2d);
    }

    private static double round(double value) {
        return Math.round(value * 10000d) / 10000d;
    }
}
