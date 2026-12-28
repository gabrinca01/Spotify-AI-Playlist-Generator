package com.gabriele.spotifyai.evaluation.retrieval;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Abstention and ranking averages for one strategy on one split.
 *
 * <p>Definitions:
 * <ul>
 *   <li>False-accept rate: among no-match queries, fraction incorrectly accepted.</li>
 *   <li>False-reject rate: among queries with relevant labels, fraction incorrectly rejected.</li>
 *   <li>Coverage: fraction of all queries accepted.</li>
 *   <li>Acceptance precision: among accepted queries, fraction that have a relevant label.</li>
 *   <li>Acceptance recall: among queries with relevant labels, fraction accepted.</li>
 *   <li>Ranking metrics on positive queries use the accepted ranking. Rejected positives
 *       contribute 0 to ranking metrics. No-match queries leave ranking metrics undefined.</li>
 * </ul>
 */
public final class AbstentionMetrics {

    private AbstentionMetrics() {
    }

    public static Summary summarize(List<Decision> decisions) {
        int total = 0;
        int accepted = 0;
        int withRelevant = 0;
        int noMatch = 0;
        int falseAccept = 0;
        int falseReject = 0;
        int acceptedWithRelevant = 0;
        List<Double> precision3 = new ArrayList<>();
        List<Double> precision5 = new ArrayList<>();
        List<Double> recall3 = new ArrayList<>();
        List<Double> recall5 = new ArrayList<>();
        List<Double> mrr = new ArrayList<>();
        List<Double> ndcg3 = new ArrayList<>();
        List<Double> ndcg5 = new ArrayList<>();
        List<Double> acceptedPrecision3 = new ArrayList<>();
        List<Double> acceptedPrecision5 = new ArrayList<>();
        List<Double> acceptedRecall3 = new ArrayList<>();
        List<Double> acceptedRecall5 = new ArrayList<>();
        List<Double> acceptedMrr = new ArrayList<>();
        List<Double> acceptedNdcg3 = new ArrayList<>();
        List<Double> acceptedNdcg5 = new ArrayList<>();
        for (Decision decision : decisions) {
            total++;
            boolean relevant = decision.hasRelevantLabel();
            if (relevant) {
                withRelevant++;
            } else {
                noMatch++;
            }
            if (decision.accepted()) {
                accepted++;
                if (relevant) {
                    acceptedWithRelevant++;
                } else {
                    falseAccept++;
                }
            } else if (relevant) {
                falseReject++;
            }
            if (relevant) {
                List<String> ranked = decision.accepted() ? decision.acceptedIds() : List.of();
                Map<String, Integer> grades = decision.grades();
                precision3.add(RetrievalMetrics.precisionAtK(ranked, grades, 3));
                precision5.add(RetrievalMetrics.precisionAtK(ranked, grades, 5));
                recall3.add(RetrievalMetrics.recallAtK(ranked, grades, 3));
                recall5.add(RetrievalMetrics.recallAtK(ranked, grades, 5));
                mrr.add(RetrievalMetrics.reciprocalRank(ranked, grades));
                ndcg3.add(RetrievalMetrics.ndcgAtK(ranked, grades, 3));
                ndcg5.add(RetrievalMetrics.ndcgAtK(ranked, grades, 5));
                if (decision.accepted()) {
                    acceptedPrecision3.add(RetrievalMetrics.precisionAtK(ranked, grades, 3));
                    acceptedPrecision5.add(RetrievalMetrics.precisionAtK(ranked, grades, 5));
                    acceptedRecall3.add(RetrievalMetrics.recallAtK(ranked, grades, 3));
                    acceptedRecall5.add(RetrievalMetrics.recallAtK(ranked, grades, 5));
                    acceptedMrr.add(RetrievalMetrics.reciprocalRank(ranked, grades));
                    acceptedNdcg3.add(RetrievalMetrics.ndcgAtK(ranked, grades, 3));
                    acceptedNdcg5.add(RetrievalMetrics.ndcgAtK(ranked, grades, 5));
                }
            }
        }
        return new Summary(
                mean(precision3), mean(precision5), mean(recall3), mean(recall5),
                mean(mrr), mean(ndcg3), mean(ndcg5),
                mean(acceptedPrecision3), mean(acceptedPrecision5), mean(acceptedRecall3),
                mean(acceptedRecall5), mean(acceptedMrr), mean(acceptedNdcg3), mean(acceptedNdcg5),
                total == 0 ? 0d : accepted / (double) total,
                withRelevant == 0 ? null : falseReject / (double) withRelevant,
                noMatch == 0 ? null : falseAccept / (double) noMatch,
                accepted == 0 ? null : acceptedWithRelevant / (double) accepted,
                withRelevant == 0 ? null : acceptedWithRelevant / (double) withRelevant);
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

    /**
     * One query decision for a strategy.
     */
    public record Decision(
            String caseId,
            String split,
            boolean hasRelevantLabel,
            boolean accepted,
            List<String> acceptedIds,
            Map<String, Integer> grades) {

        public Decision {
            acceptedIds = acceptedIds == null ? List.of() : List.copyOf(acceptedIds);
            grades = grades == null ? Map.of() : Map.copyOf(grades);
        }
    }

    public record Summary(
            Double precisionAt3,
            Double precisionAt5,
            Double recallAt3,
            Double recallAt5,
            Double reciprocalRank,
            Double ndcgAt3,
            Double ndcgAt5,
            Double acceptedPrecisionAt3,
            Double acceptedPrecisionAt5,
            Double acceptedRecallAt3,
            Double acceptedRecallAt5,
            Double acceptedReciprocalRank,
            Double acceptedNdcgAt3,
            Double acceptedNdcgAt5,
            double coverage,
            Double falseRejectRate,
            Double falseAcceptRate,
            Double acceptancePrecision,
            Double acceptanceRecall) {
    }
}
