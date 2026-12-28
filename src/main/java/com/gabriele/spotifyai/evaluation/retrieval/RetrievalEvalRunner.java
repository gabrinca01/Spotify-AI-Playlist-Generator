package com.gabriele.spotifyai.evaluation.retrieval;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.IntSupplier;
import java.util.function.Supplier;

/**
 * Scores a retrieval dataset. It does not open a database or an embedding client.
 * The {@link RetrievalEvalSubject} does that work and is responsible for isolation.
 */
public final class RetrievalEvalRunner {

    public static final int PRIMARY_CUTOFF = 5;
    public static final int SECONDARY_CUTOFF = 3;
    /** Largest corpus the evaluation may read. The public search API stays at 10. */
    public static final int CANDIDATE_LIMIT = 50;

    private final RetrievalEvalSubject subject;

    public RetrievalEvalRunner(RetrievalEvalSubject subject) {
        this.subject = Objects.requireNonNull(subject, "subject");
    }

    public RetrievalEvalReport run(
            RetrievalEvalDataset dataset,
            String embeddingProvider,
            String embeddingModel,
            int embeddingDimensions,
            boolean semanticVectors) {
        return run(dataset, () -> embeddingProvider, () -> embeddingModel, () -> embeddingDimensions, semanticVectors);
    }

    /**
     * Same scoring as {@link #run(RetrievalEvalDataset, String, String, int, boolean)}.
     * The provider, model and dimensions are read after the queries, so a live subject
     * can record the vector that was actually returned.
     */
    public RetrievalEvalReport run(
            RetrievalEvalDataset dataset,
            Supplier<String> embeddingProvider,
            Supplier<String> embeddingModel,
            IntSupplier embeddingDimensions,
            boolean semanticVectors) {
        Objects.requireNonNull(dataset, "dataset");
        Objects.requireNonNull(embeddingProvider, "embeddingProvider");
        Objects.requireNonNull(embeddingModel, "embeddingModel");
        Objects.requireNonNull(embeddingDimensions, "embeddingDimensions");
        Instant started = Instant.now();
        List<RetrievalCaseResult> cases = new ArrayList<>();
        boolean completed = true;
        String unavailableReason = null;
        for (RetrievalEvalCase evalCase : dataset.cases()) {
            try {
                int requested = Math.min(CANDIDATE_LIMIT, Math.max(1, evalCase.memories().size()));
                RetrievalQueryResult result = subject.retrieve(evalCase, requested);
                cases.add(score(evalCase, result, null));
            } catch (RuntimeException ex) {
                completed = false;
                unavailableReason = ex.getMessage() == null ? ex.getClass().getSimpleName() : ex.getMessage();
                cases.add(score(evalCase, RetrievalQueryResult.labels(List.of(), Duration.ZERO), unavailableReason));
                break;
            }
        }
        Instant finished = Instant.now();
        return assemble(dataset, embeddingProvider.get(), embeddingModel.get(), embeddingDimensions.getAsInt(),
                semanticVectors,
                completed, unavailableReason, started, finished, cases);
    }

    private static RetrievalEvalReport assemble(
            RetrievalEvalDataset dataset,
            String embeddingProvider,
            String embeddingModel,
            int embeddingDimensions,
            boolean semanticVectors,
            boolean completed,
            String unavailableReason,
            Instant started,
            Instant finished,
            List<RetrievalCaseResult> cases) {
        int scored = 0;
        int undefined = 0;
        int failed = 0;
        List<Double> precision3 = new ArrayList<>();
        List<Double> precision5 = new ArrayList<>();
        List<Double> recall3 = new ArrayList<>();
        List<Double> recall5 = new ArrayList<>();
        List<Double> mrr = new ArrayList<>();
        List<Double> ndcg3 = new ArrayList<>();
        List<Double> ndcg5 = new ArrayList<>();
        List<Duration> latencies = new ArrayList<>();
        for (RetrievalCaseResult result : cases) {
            if (result.error() != null) {
                failed++;
                continue;
            }
            if (result.precisionAt5() == null) {
                undefined++;
            } else {
                scored++;
                precision3.add(result.precisionAt3());
                precision5.add(result.precisionAt5());
                recall3.add(result.recallAt3());
                recall5.add(result.recallAt5());
                mrr.add(result.reciprocalRank());
                ndcg3.add(result.ndcgAt3());
                ndcg5.add(result.ndcgAt5());
            }
            if (result.latencyMillis() != null) {
                latencies.add(Duration.ofNanos((long) (result.latencyMillis() * 1_000_000d)));
            }
        }
        Map<String, Double> metrics = new LinkedHashMap<>();
        put(metrics, "precision@3", mean(precision3));
        put(metrics, "precision@5", mean(precision5));
        put(metrics, "recall@3", mean(recall3));
        put(metrics, "recall@5", mean(recall5));
        put(metrics, "mrr", mean(mrr));
        put(metrics, "ndcg@3", mean(ndcg3));
        put(metrics, "ndcg@5", mean(ndcg5));
        return new RetrievalEvalReport(
                UUID.randomUUID().toString(),
                started,
                finished,
                dataset.name(),
                dataset.version(),
                embeddingProvider,
                embeddingModel,
                embeddingDimensions,
                semanticVectors,
                completed,
                unavailableReason,
                List.of(SECONDARY_CUTOFF, PRIMARY_CUTOFF),
                cases.size(),
                scored,
                undefined,
                failed,
                metrics,
                RetrievalMetrics.latency(latencies),
                cases);
    }

    private static RetrievalCaseResult score(
            RetrievalEvalCase evalCase,
            RetrievalQueryResult result,
            String error) {
        Map<String, Integer> grades = RetrievalMetrics.gradesById(evalCase.memories());
        List<String> rankedIds = result.rankedMemoryIds();
        List<RetrievedMemory> retrieved = new ArrayList<>();
        Double nearest = null;
        Double nearestRelevant = null;
        Double nearestIrrelevant = null;
        for (int i = 0; i < result.hits().size(); i++) {
            RetrievalHit hit = result.hits().get(i);
            int grade = grades.getOrDefault(hit.memoryId(), 0);
            retrieved.add(new RetrievedMemory(hit.memoryId(), grade, i + 1, hit.cosineDistance()));
            if (hit.cosineDistance() == null || !Double.isFinite(hit.cosineDistance())) {
                continue;
            }
            nearest = min(nearest, hit.cosineDistance());
            if (grade >= RetrievalMetrics.RELEVANT_AT_LEAST) {
                nearestRelevant = min(nearestRelevant, hit.cosineDistance());
            } else {
                nearestIrrelevant = min(nearestIrrelevant, hit.cosineDistance());
            }
        }
        Double latencyMillis = error == null ? result.latency().toNanos() / 1_000_000d : null;
        if (error != null) {
            return new RetrievalCaseResult(
                    evalCase.id(), evalCase.category(), evalCase.query(), evalCase.split(),
                    rankedIds, grades, List.of(), null, null, null,
                    null, null, null, null, null, null, null, null, error);
        }
        return new RetrievalCaseResult(
                evalCase.id(),
                evalCase.category(),
                evalCase.query(),
                evalCase.split(),
                rankedIds,
                grades,
                retrieved,
                nearest,
                nearestRelevant,
                nearestIrrelevant,
                RetrievalMetrics.precisionAtK(rankedIds, grades, SECONDARY_CUTOFF),
                RetrievalMetrics.precisionAtK(rankedIds, grades, PRIMARY_CUTOFF),
                RetrievalMetrics.recallAtK(rankedIds, grades, SECONDARY_CUTOFF),
                RetrievalMetrics.recallAtK(rankedIds, grades, PRIMARY_CUTOFF),
                RetrievalMetrics.reciprocalRank(rankedIds, grades),
                RetrievalMetrics.ndcgAtK(rankedIds, grades, SECONDARY_CUTOFF),
                RetrievalMetrics.ndcgAtK(rankedIds, grades, PRIMARY_CUTOFF),
                latencyMillis,
                null);
    }

    private static Double min(Double current, double value) {
        return current == null || value < current ? value : current;
    }

    private static void put(Map<String, Double> metrics, String name, Double value) {
        if (value != null) {
            metrics.put(name, value);
        }
    }

    private static Double mean(List<Double> values) {
        if (values.isEmpty()) {
            return null;
        }
        double sum = 0d;
        for (Double value : values) {
            sum += value;
        }
        return sum / values.size();
    }
}
