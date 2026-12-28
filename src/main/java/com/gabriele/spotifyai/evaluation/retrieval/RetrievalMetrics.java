package com.gabriele.spotifyai.evaluation.retrieval;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Retrieval metrics for one labelled query.
 *
 * <p>Conventions:
 * <ul>
 *   <li>A memory is relevant when its grade is at least {@value #RELEVANT_AT_LEAST}.
 *       Grade 0 is irrelevant. Grades 1–3 are relevant and are also used by nDCG.</li>
 *   <li>Precision@K is the number of relevant memories in the first K ranks, divided by K.
 *       A shorter result list does not shrink the denominator. An empty list scores 0
 *       when the query has at least one relevant label.</li>
 *   <li>Recall@K is the number of distinct relevant labels in the first K ranks, divided
 *       by the number of relevant labels. An empty list scores 0 when labels exist.</li>
 *   <li>MRR is {@code 1 / rank} of the first relevant memory, using a 1-based rank.
 *       It is 0 when the result list contains none.</li>
 *   <li>nDCG@K uses gain {@code 2^grade - 1} and discounts by {@code log2(rank + 1)}.
 *       The ideal ranking is the case's own grades, highest first. A retrieved id with
 *       no label counts as grade 0. An empty list scores 0 when the ideal gain is positive.</li>
 *   <li>A memory id counts once. A later copy does not raise precision or recall, and it
 *       adds no nDCG gain. The first copy keeps its rank.</li>
 *   <li>When a query has no relevant label, precision, recall, MRR and nDCG are undefined
 *       and these methods return {@code null}. They are left out of averages. They are
 *       not treated as 0 or as 1.</li>
 *   <li>Latency summaries use successful query durations only. The median of an even
 *       count is the mean of the two central values. p95 is the nearest-rank value:
 *       sort ascending and take the value at {@code ceil(0.95 * n)}, 1-based.</li>
 * </ul>
 */
public final class RetrievalMetrics {

    public static final int RELEVANT_AT_LEAST = 1;

    private RetrievalMetrics() {
    }

    public static Double precisionAtK(List<String> rankedIds, Map<String, Integer> grades, int k) {
        requireK(k);
        if (!hasRelevantLabel(grades)) {
            return null;
        }
        return relevantInTop(rankedIds, grades, k) / (double) k;
    }

    public static Double recallAtK(List<String> rankedIds, Map<String, Integer> grades, int k) {
        requireK(k);
        int relevantLabels = relevantLabelCount(grades);
        if (relevantLabels == 0) {
            return null;
        }
        return relevantInTop(rankedIds, grades, k) / (double) relevantLabels;
    }

    public static Double reciprocalRank(List<String> rankedIds, Map<String, Integer> grades) {
        if (!hasRelevantLabel(grades)) {
            return null;
        }
        List<String> ranked = rankedIds == null ? List.of() : rankedIds;
        for (int i = 0; i < ranked.size(); i++) {
            if (grade(grades, ranked.get(i)) >= RELEVANT_AT_LEAST) {
                return 1d / (i + 1);
            }
        }
        return 0d;
    }

    public static Double ndcgAtK(List<String> rankedIds, Map<String, Integer> grades, int k) {
        requireK(k);
        double ideal = idealDcg(grades, k);
        if (ideal == 0d) {
            return null;
        }
        return dcg(rankedIds, grades, k) / ideal;
    }

    public static LatencySummary latency(List<Duration> samples) {
        if (samples == null || samples.isEmpty()) {
            return null;
        }
        List<Double> millis = new ArrayList<>();
        for (Duration sample : samples) {
            if (sample == null || sample.isNegative()) {
                throw new IllegalArgumentException("latency samples must be zero or positive");
            }
            millis.add(sample.toNanos() / 1_000_000d);
        }
        millis.sort(Comparator.naturalOrder());
        double sum = 0d;
        for (double value : millis) {
            sum += value;
        }
        double median;
        int n = millis.size();
        if (n % 2 == 1) {
            median = millis.get(n / 2);
        } else {
            median = (millis.get(n / 2 - 1) + millis.get(n / 2)) / 2d;
        }
        int rank = (int) Math.ceil(0.95d * n);
        int index = Math.min(n - 1, Math.max(0, rank - 1));
        return new LatencySummary(sum / n, median, millis.get(index));
    }

    public static Map<String, Integer> gradesById(List<RetrievalEvalMemory> memories) {
        Map<String, Integer> grades = new HashMap<>();
        if (memories == null) {
            return grades;
        }
        for (RetrievalEvalMemory memory : memories) {
            grades.put(memory.id(), memory.grade());
        }
        return grades;
    }

    private static int relevantInTop(List<String> rankedIds, Map<String, Integer> grades, int k) {
        List<String> ranked = rankedIds == null ? List.of() : rankedIds;
        Set<String> seen = new HashSet<>();
        int hits = 0;
        int limit = Math.min(k, ranked.size());
        for (int i = 0; i < limit; i++) {
            String id = ranked.get(i);
            if (id == null || !seen.add(id)) {
                continue;
            }
            if (grade(grades, id) >= RELEVANT_AT_LEAST) {
                hits++;
            }
        }
        return hits;
    }

    private static boolean hasRelevantLabel(Map<String, Integer> grades) {
        return relevantLabelCount(grades) > 0;
    }

    private static int relevantLabelCount(Map<String, Integer> grades) {
        if (grades == null || grades.isEmpty()) {
            return 0;
        }
        int count = 0;
        for (int grade : grades.values()) {
            if (grade >= RELEVANT_AT_LEAST) {
                count++;
            }
        }
        return count;
    }

    private static double dcg(List<String> rankedIds, Map<String, Integer> grades, int k) {
        List<String> ranked = rankedIds == null ? List.of() : rankedIds;
        Set<String> seen = new HashSet<>();
        double sum = 0d;
        int limit = Math.min(k, ranked.size());
        for (int i = 0; i < limit; i++) {
            String id = ranked.get(i);
            int relevance = id != null && seen.add(id) ? grade(grades, id) : 0;
            sum += gain(relevance) / log2(i + 2);
        }
        return sum;
    }

    private static double idealDcg(Map<String, Integer> grades, int k) {
        if (grades == null || grades.isEmpty()) {
            return 0d;
        }
        List<Integer> ideal = new ArrayList<>(grades.values());
        ideal.sort(Comparator.reverseOrder());
        double sum = 0d;
        int limit = Math.min(k, ideal.size());
        for (int i = 0; i < limit; i++) {
            sum += gain(ideal.get(i)) / log2(i + 2);
        }
        return sum;
    }

    private static double gain(int grade) {
        return Math.pow(2d, Math.max(0, grade)) - 1d;
    }

    private static double log2(int value) {
        return Math.log(value) / Math.log(2d);
    }

    private static int grade(Map<String, Integer> grades, String id) {
        if (grades == null || id == null) {
            return 0;
        }
        return grades.getOrDefault(id, 0);
    }

    private static void requireK(int k) {
        if (k < 1) {
            throw new IllegalArgumentException("k must be at least 1");
        }
    }

    /**
     * @param averageMillis mean query time
     * @param medianMillis median query time
     * @param p95Millis nearest-rank 95th percentile
     */
    public record LatencySummary(double averageMillis, double medianMillis, double p95Millis) {
    }
}
