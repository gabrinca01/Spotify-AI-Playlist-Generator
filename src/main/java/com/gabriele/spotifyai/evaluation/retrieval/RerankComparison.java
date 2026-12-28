package com.gabriele.spotifyai.evaluation.retrieval;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

/**
 * Compares three ways to order the same retrieved memories.
 *
 * <p>Baseline keeps BGE-M3 cosine order. Distance cutoffs use the already
 * observed calibration candidates and do not become a production setting.
 * Cross-encoder scores reorder the same ids. A higher score is more relevant.
 * Score floors are chosen on the calibration split and only then scored on
 * validation. A score is not a probability.
 */
public final class RerankComparison {

    /** Observed v2 strict distance. Not a production cutoff. */
    public static final double KNOWN_STRICT_DISTANCE = 0.167d;
    /** Observed v2 wide distance. Not a production cutoff. */
    public static final double KNOWN_WIDE_DISTANCE = 0.3819d;

    private RerankComparison() {
    }

    /**
     * Higher score first. Equal scores keep the earlier BGE-M3 rank.
     */
    public static List<String> orderByScore(List<RerankComparisonReport.HitScore> hits) {
        List<RerankComparisonReport.HitScore> ordered = new ArrayList<>(hits);
        ordered.sort(Comparator.comparingDouble(RerankComparisonReport.HitScore::score).reversed()
                .thenComparingInt(RerankComparisonReport.HitScore::originalRank));
        List<String> ids = new ArrayList<>();
        for (RerankComparisonReport.HitScore hit : ordered) {
            ids.add(hit.memoryId());
        }
        return ids;
    }

    public static RerankComparisonReport compare(
            List<RetrievalCaseResult> baseline,
            Map<String, List<RerankScore>> scoresByCase,
            String rerankerModel,
            int configuredCandidateLimit,
            boolean rerankerMeasured) {
        List<RetrievalCaseResult> usable = new ArrayList<>();
        for (RetrievalCaseResult result : baseline) {
            if (result.error() == null) {
                usable.add(result);
            }
        }
        boolean distances = distancesPresent(usable);
        List<Prepared> prepared = new ArrayList<>();
        boolean setsMatch = true;
        int largestRetrieved = 0;
        for (RetrievalCaseResult result : usable) {
            Prepared row = prepare(result, scoresByCase.get(result.caseId()));
            prepared.add(row);
            setsMatch = setsMatch && row.matches;
            largestRetrieved = Math.max(largestRetrieved, result.retrieved().size());
        }

        Map<String, List<Prepared>> bySplit = new LinkedHashMap<>();
        for (Prepared row : prepared) {
            bySplit.computeIfAbsent(splitOf(row.result), key -> new ArrayList<>()).add(row);
        }
        List<RerankComparisonReport.StrategyMetrics> strategies = new ArrayList<>();
        for (Map.Entry<String, List<Prepared>> entry : bySplit.entrySet()) {
            strategies.add(score(entry.getValue(), "baseline", entry.getKey(), null, Acceptance.ALL));
            if (distances) {
                strategies.add(score(entry.getValue(), "distance-strict", entry.getKey(),
                        KNOWN_STRICT_DISTANCE, Acceptance.DISTANCE));
                strategies.add(score(entry.getValue(), "distance-wide", entry.getKey(),
                        KNOWN_WIDE_DISTANCE, Acceptance.DISTANCE));
            }
            strategies.add(score(entry.getValue(), "rerank", entry.getKey(), null, Acceptance.RERANK));
        }

        StringBuilder note = new StringBuilder();
        note.append("BGE-M3 retrieves candidates. The cross-encoder only reorders that same set. ");
        note.append("A reranker score is a raw relevance value, not a probability. ");
        note.append("Distance cutoffs 0.167 and 0.3819 are the observed v2 candidates and are not production settings. ");
        note.append("No production threshold was selected. ");
        if (!rerankerMeasured) {
            note.append("These reranker scores were not measured by a local cross-encoder. ");
        }
        if (!setsMatch) {
            note.append("At least one case gave the reranker a different candidate set, so that case was not reranked. ");
        }
        if (configuredCandidateLimit > 0 && largestRetrieved > configuredCandidateLimit) {
            note.append("The configured candidate limit is ")
                    .append(configuredCandidateLimit)
                    .append(" but the comparison kept all ")
                    .append(largestRetrieved)
                    .append(" retrieved candidates so both strategies see the same set. ");
        }
        if (!distances) {
            note.append("Cosine distances were not measured, so the distance strategies were omitted. ");
        }

        boolean split = bySplit.containsKey("calibration") && bySplit.containsKey("validation");
        List<RerankComparisonReport.ScoreOperatingPoint> points = List.of();
        List<RerankComparisonReport.StrategyMetrics> validationPoints = new ArrayList<>();
        boolean reliable = false;
        if (!split) {
            note.append("The results have no calibration and validation split, so no rerank score floor was chosen.");
        } else if (!setsMatch) {
            note.append("Score floors were not chosen because a candidate set did not match.");
        } else {
            List<Prepared> calibration = matching(bySplit.get("calibration"));
            List<Double> floors = scoreFloors(calibration);
            List<RerankComparisonReport.StrategyMetrics> calibrationSweep = new ArrayList<>();
            for (double floor : floors) {
                calibrationSweep.add(score(calibration, "rerank-score", "calibration", floor, Acceptance.SCORE));
            }
            points = choose(calibrationSweep, calibration, note);
            for (RerankComparisonReport.ScoreOperatingPoint point : points) {
                validationPoints.add(score(matching(bySplit.get("validation")), "rerank-score",
                        "validation", point.minimumScore(), Acceptance.SCORE));
            }
            reliable = reliable(points);
            if (!reliable) {
                note.append("The calibration scores do not support a reliable abstention floor. ");
            }
            note.append("Validation scores were not used to choose a floor.");
        }

        List<RerankComparisonReport.QueryComparison> queries = new ArrayList<>();
        for (Prepared row : prepared) {
            queries.add(row.view());
        }
        return new RerankComparisonReport(
                rerankerModel, rerankerMeasured, configuredCandidateLimit, setsMatch, distances, reliable,
                strategies, points, validationPoints, note.toString().trim(), queries);
    }

    private static Prepared prepare(RetrievalCaseResult result, List<RerankScore> scores) {
        Map<String, Double> byId = new LinkedHashMap<>();
        boolean duplicate = false;
        if (scores != null) {
            for (RerankScore score : scores) {
                if (byId.put(score.memoryId(), score.score()) != null) {
                    duplicate = true;
                }
            }
        }
        List<String> baselineIds = new ArrayList<>();
        List<RerankComparisonReport.HitScore> hits = new ArrayList<>();
        boolean finite = true;
        for (RetrievedMemory memory : result.retrieved()) {
            baselineIds.add(memory.memoryId());
            Double score = byId.get(memory.memoryId());
            if (score == null || !Double.isFinite(score)) {
                finite = false;
            }
            hits.add(new RerankComparisonReport.HitScore(
                    memory.memoryId(), memory.grade(), memory.rank(), memory.cosineDistance(), score));
        }
        boolean matches = !duplicate && finite && scores != null && byId.size() == result.retrieved().size();
        List<String> reranked = matches ? orderByScore(hits) : List.of();
        return new Prepared(result, matches, baselineIds, reranked, hits);
    }

    private static List<Prepared> matching(List<Prepared> rows) {
        List<Prepared> matching = new ArrayList<>();
        for (Prepared row : rows) {
            if (row.matches) {
                matching.add(row);
            }
        }
        return matching;
    }

    private static List<Double> scoreFloors(List<Prepared> calibration) {
        TreeSet<Double> floors = new TreeSet<>();
        for (Prepared row : calibration) {
            for (RerankComparisonReport.HitScore hit : row.hits) {
                if (hit.score() != null && Double.isFinite(hit.score())) {
                    floors.add(hit.score());
                }
            }
        }
        return new ArrayList<>(floors);
    }

    private static List<RerankComparisonReport.ScoreOperatingPoint> choose(
            List<RerankComparisonReport.StrategyMetrics> sweep,
            List<Prepared> calibration,
            StringBuilder note) {
        List<RerankComparisonReport.StrategyMetrics> usable = new ArrayList<>();
        for (RerankComparisonReport.StrategyMetrics point : sweep) {
            if (point.falseAcceptRate() != null && point.falseAcceptRate() == 0d
                    && point.abstentionRate() != null && point.abstentionRate() < 1d) {
                usable.add(point);
            }
        }
        Double median = medianRelevantScore(calibration);
        if (usable.isEmpty()) {
            if (median == null) {
                note.append("Calibration has no relevant rerank score, so no floor was chosen. ");
                return List.of();
            }
            note.append("No calibration floor accepts a relevant memory without also accepting a no-match query. ");
            return List.of(new RerankComparisonReport.ScoreOperatingPoint(
                    "reference-median-relevant-score", median,
                    "Not a recommendation. Calibration cannot separate relevant and irrelevant scores.",
                    metricsAt(sweep, median)));
        }
        RerankComparisonReport.StrategyMetrics wide = usable.get(0);
        RerankComparisonReport.StrategyMetrics strict = usable.get(usable.size() - 1);
        List<RerankComparisonReport.ScoreOperatingPoint> points = new ArrayList<>();
        points.add(new RerankComparisonReport.ScoreOperatingPoint(
                "no-false-accept-wide", wide.cutoff(),
                "Lowest calibration score floor with no observed false accept that still returns a relevant memory.",
                wide));
        if (strict.cutoff() != null && !strict.cutoff().equals(wide.cutoff())) {
            points.add(new RerankComparisonReport.ScoreOperatingPoint(
                    "no-false-accept-strict", strict.cutoff(),
                    "Highest calibration score floor with no observed false accept that still returns a relevant memory.",
                    strict));
        }
        if (median != null) {
            RerankComparisonReport.StrategyMetrics reference = metricsAt(sweep, median);
            if (reference == null) {
                reference = score(calibration, "rerank-score", "calibration", median, Acceptance.SCORE);
            }
            points.add(new RerankComparisonReport.ScoreOperatingPoint(
                    "reference-median-relevant-score", median,
                    "Median of the best relevant calibration score. Not a recommendation.",
                    reference));
        }
        return points;
    }

    private static RerankComparisonReport.StrategyMetrics metricsAt(
            List<RerankComparisonReport.StrategyMetrics> sweep, double floor) {
        for (RerankComparisonReport.StrategyMetrics point : sweep) {
            if (point.cutoff() != null && point.cutoff() == floor) {
                return point;
            }
        }
        return null;
    }

    private static boolean reliable(List<RerankComparisonReport.ScoreOperatingPoint> points) {
        RerankComparisonReport.StrategyMetrics chosen = null;
        for (RerankComparisonReport.ScoreOperatingPoint point : points) {
            if ("no-false-accept-wide".equals(point.name()) || "no-false-accept-strict".equals(point.name())) {
                chosen = point.calibration();
            }
        }
        return chosen != null
                && chosen.falseAcceptRate() != null && chosen.falseAcceptRate() == 0d
                && chosen.abstentionRate() != null && chosen.abstentionRate() <= 0.5d
                && chosen.recallAt5() != null && chosen.recallAt5() >= 0.5d;
    }

    private static Double medianRelevantScore(List<Prepared> calibration) {
        List<Double> best = new ArrayList<>();
        for (Prepared row : calibration) {
            if (!hasRelevant(row.result)) {
                continue;
            }
            Double highest = null;
            for (RerankComparisonReport.HitScore hit : row.hits) {
                if (hit.grade() >= RetrievalMetrics.RELEVANT_AT_LEAST && hit.score() != null
                        && (highest == null || hit.score() > highest)) {
                    highest = hit.score();
                }
            }
            if (highest != null) {
                best.add(highest);
            }
        }
        best.sort(Double::compare);
        if (best.isEmpty()) {
            return null;
        }
        int middle = best.size() / 2;
        if (best.size() % 2 == 1) {
            return best.get(middle);
        }
        return (best.get(middle - 1) + best.get(middle)) / 2d;
    }

    private static RerankComparisonReport.StrategyMetrics score(
            List<Prepared> rows, String strategy, String split, Double cutoff, Acceptance acceptance) {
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
        for (Prepared row : rows) {
            if (acceptance == Acceptance.RERANK && !row.matches) {
                continue;
            }
            counted++;
            List<String> accepted = accepted(row, cutoff, acceptance);
            if (!accepted.isEmpty()) {
                covered++;
            }
            if (hasRelevant(row.result)) {
                withRelevant++;
                if (accepted.isEmpty()) {
                    abstained++;
                }
                Map<String, Integer> grades = row.result.grades();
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
        return new RerankComparisonReport.StrategyMetrics(
                strategy, split, cutoff,
                mean(precision3), mean(precision5), mean(recall3), mean(recall5),
                mean(mrr), mean(ndcg3), mean(ndcg5),
                coverage, abstention, falseAcceptRate);
    }

    private static List<String> accepted(Prepared row, Double cutoff, Acceptance acceptance) {
        if (acceptance == Acceptance.ALL) {
            return row.baselineIds;
        }
        if (acceptance == Acceptance.RERANK) {
            return row.matches ? row.rerankedIds : List.of();
        }
        if (acceptance == Acceptance.DISTANCE) {
            List<String> ids = new ArrayList<>();
            for (RetrievedMemory memory : row.result.retrieved()) {
                if (memory.cosineDistance() != null && cutoff != null && memory.cosineDistance() <= cutoff) {
                    ids.add(memory.memoryId());
                }
            }
            return ids;
        }
        List<String> ids = new ArrayList<>();
        for (String id : row.rerankedIds) {
            for (RerankComparisonReport.HitScore hit : row.hits) {
                if (hit.memoryId().equals(id) && hit.score() != null && cutoff != null && hit.score() >= cutoff) {
                    ids.add(id);
                    break;
                }
            }
        }
        return ids;
    }

    private static boolean distancesPresent(List<RetrievalCaseResult> results) {
        boolean any = false;
        for (RetrievalCaseResult result : results) {
            for (RetrievedMemory memory : result.retrieved()) {
                any = true;
                if (memory.cosineDistance() == null || !Double.isFinite(memory.cosineDistance())) {
                    return false;
                }
            }
        }
        return any;
    }

    private static boolean hasRelevant(RetrievalCaseResult result) {
        for (int grade : result.grades().values()) {
            if (grade >= RetrievalMetrics.RELEVANT_AT_LEAST) {
                return true;
            }
        }
        return false;
    }

    private static String splitOf(RetrievalCaseResult result) {
        return result.split() == null ? "unspecified" : result.split();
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

    private enum Acceptance {
        ALL, DISTANCE, RERANK, SCORE
    }

    private static final class Prepared {
        private final RetrievalCaseResult result;
        private final boolean matches;
        private final List<String> baselineIds;
        private final List<String> rerankedIds;
        private final List<RerankComparisonReport.HitScore> hits;

        private Prepared(
                RetrievalCaseResult result,
                boolean matches,
                List<String> baselineIds,
                List<String> rerankedIds,
                List<RerankComparisonReport.HitScore> hits) {
            this.result = result;
            this.matches = matches;
            this.baselineIds = baselineIds;
            this.rerankedIds = rerankedIds;
            this.hits = hits;
        }

        private RerankComparisonReport.QueryComparison view() {
            return new RerankComparisonReport.QueryComparison(
                    result.caseId(), result.split(), result.query(), matches, baselineIds, rerankedIds, hits);
        }
    }
}
