package com.gabriele.spotifyai.evaluation.retrieval;

import java.security.MessageDigest;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.function.Function;

/**
 * Evaluates abstention strategies on identical candidate sets.
 *
 * <p>Calibration chooses parameters. Validation and test only score frozen
 * configurations. No production threshold is written. Reranker scores stay raw logits.
 */
public final class AbstentionExperiment {

    public static final double KNOWN_STRICT_DISTANCE = 0.167d;
    public static final double KNOWN_WIDE_DISTANCE = 0.3819d;

    private AbstentionExperiment() {
    }

    public static AbstentionExperimentReport run(
            RetrievalEvalDataset dataset,
            List<RetrievalCaseResult> baseline,
            Map<String, List<RerankScore>> scoresByCase,
            String embeddingProvider,
            String embeddingModel,
            int embeddingDimensions,
            String rerankerModel,
            boolean rerankerMeasured,
            String datasetChecksum) {
        List<AbstentionCaseSignals> signals = new ArrayList<>();
        boolean setsMatch = true;
        for (RetrievalCaseResult result : baseline) {
            if (result.error() != null) {
                continue;
            }
            AbstentionCaseSignals row = AbstentionCaseSignals.from(result, scoresByCase.get(result.caseId()));
            signals.add(row);
            setsMatch = setsMatch && row.candidateSetMatches();
        }
        List<AbstentionCaseSignals> calibration = split(signals, "calibration");
        List<AbstentionCaseSignals> validation = split(signals, "validation");
        List<AbstentionCaseSignals> test = split(signals, "test");

        StringBuilder note = new StringBuilder();
        note.append("Thresholds and parameters are chosen on calibration only. ");
        note.append("Validation and test score frozen configurations. ");
        note.append("Reranker scores are raw logits, not probabilities. ");
        note.append("No production threshold was selected. ");
        if (!rerankerMeasured) {
            note.append("Reranker scores were not measured by a local cross-encoder. ");
        }
        if (!setsMatch) {
            note.append("At least one case had a mismatched candidate set for reranking. ");
        }

        Double bestCosine = chooseDistance(calibration, note);
        Double bestMargin = chooseMargin(calibration, note);
        double[] combinedEmb = chooseCombinedEmbedding(calibration, note);
        Double bestRerankFloor = chooseRerankFloor(calibration, note);
        Double bestRerankMargin = chooseRerankMargin(calibration, note);
        double[] combinedAll = chooseCombinedAll(calibration, note);

        List<ConfiguredStrategy> strategies = new ArrayList<>();
        strategies.add(configured("baseline-bge-m3", "BGE-M3 baseline without abstention",
                "Always accept; keep cosine order", Map.of(),
                s -> always(s, s.baselineIds())));
        strategies.add(configured("cosine-strict-v2", "Existing strict cosine threshold (0.167)",
                "Accept candidates with distance <= 0.167", Map.of("maxDistance", KNOWN_STRICT_DISTANCE),
                s -> distance(s, KNOWN_STRICT_DISTANCE)));
        strategies.add(configured("cosine-wide-v2", "Existing wide cosine threshold (0.3819)",
                "Accept candidates with distance <= 0.3819", Map.of("maxDistance", KNOWN_WIDE_DISTANCE),
                s -> distance(s, KNOWN_WIDE_DISTANCE)));
        if (bestCosine != null) {
            strategies.add(configured("cosine-calibrated", "Best calibrated cosine threshold",
                    "Accept candidates with distance <= T; T chosen on calibration",
                    Map.of("maxDistance", bestCosine),
                    s -> distance(s, bestCosine)));
        }
        if (bestMargin != null) {
            strategies.add(configured("embedding-margin", "Top-1 / Top-2 distance margin",
                    "Accept query if (d2 - d1) >= T; return full baseline order",
                    Map.of("minMargin", bestMargin),
                    s -> marginAccept(s, bestMargin)));
        }
        if (combinedEmb != null) {
            strategies.add(configured("combined-embedding", "Combined embedding confidence",
                    "Accept if d1 <= Td and (d2 - d1) >= Tm; return distance-filtered candidates using Td",
                    Map.of("maxDistance", combinedEmb[0], "minMargin", combinedEmb[1]),
                    s -> combinedEmbedding(s, combinedEmb[0], combinedEmb[1])));
        }
        strategies.add(configured("rerank-no-abstention", "Cross-encoder reranker without abstention",
                "Always accept; reorder by raw reranker score", Map.of(),
                s -> always(s, s.candidateSetMatches() ? s.rerankedIds() : List.of())));
        if (bestRerankFloor != null) {
            strategies.add(configured("rerank-score-floor", "Cross-encoder score-floor abstention",
                    "Accept candidates with score >= T; T chosen on calibration",
                    Map.of("minScore", bestRerankFloor),
                    s -> rerankFloor(s, bestRerankFloor)));
        }
        if (bestRerankMargin != null) {
            strategies.add(configured("rerank-score-margin", "Cross-encoder top-1 / top-2 score margin",
                    "Accept query if (s1 - s2) >= T; return full reranked order",
                    Map.of("minScoreMargin", bestRerankMargin),
                    s -> rerankMarginAccept(s, bestRerankMargin)));
        }
        if (combinedAll != null) {
            strategies.add(configured("combined-embedding-rerank", "Combined embedding + reranker",
                    "Accept if d1 <= Td and s1 >= Ts; return reranked ids with score >= Ts",
                    Map.of("maxDistance", combinedAll[0], "minScore", combinedAll[1]),
                    s -> combinedAll(s, combinedAll[0], combinedAll[1])));
        }

        List<AbstentionExperimentReport.StrategyResult> results = new ArrayList<>();
        Map<String, Map<String, Boolean>> acceptedFlags = new LinkedHashMap<>();
        Map<String, Map<String, List<String>>> acceptedIds = new LinkedHashMap<>();
        for (ConfiguredStrategy strategy : strategies) {
            results.add(new AbstentionExperimentReport.StrategyResult(
                    strategy.id, strategy.label, strategy.formula, strategy.parameters,
                    AbstentionMetrics.summarize(apply(strategy, calibration)),
                    AbstentionMetrics.summarize(apply(strategy, validation)),
                    AbstentionMetrics.summarize(apply(strategy, test))));
            for (AbstentionCaseSignals row : signals) {
                AbstentionMetrics.Decision decision = strategy.decide.apply(row);
                acceptedFlags.computeIfAbsent(row.caseId(), key -> new LinkedHashMap<>())
                        .put(strategy.id, decision.accepted());
                acceptedIds.computeIfAbsent(row.caseId(), key -> new LinkedHashMap<>())
                        .put(strategy.id, decision.acceptedIds());
            }
        }

        List<AbstentionExperimentReport.CaseDetail> details = new ArrayList<>();
        for (AbstentionCaseSignals row : signals) {
            details.add(new AbstentionExperimentReport.CaseDetail(
                    row.caseId(), row.split(), row.category(), row.query(), row.hasRelevantLabel(),
                    row.bestDistance(), row.embeddingMargin(), row.bestRerankScore(), row.rerankMargin(),
                    acceptedFlags.getOrDefault(row.caseId(), Map.of()),
                    acceptedIds.getOrDefault(row.caseId(), Map.of())));
        }

        return new AbstentionExperimentReport(
                dataset == null ? null : dataset.name(),
                dataset == null ? null : dataset.version(),
                datasetChecksum,
                embeddingProvider,
                embeddingModel,
                embeddingDimensions,
                rerankerModel,
                rerankerMeasured,
                setsMatch,
                Instant.now(),
                note.toString().trim(),
                results,
                details);
    }

    public static String checksum(byte[] jsonBytes) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(jsonBytes);
            return HexFormat.of().formatHex(digest);
        } catch (Exception ex) {
            return "unavailable";
        }
    }

    public static String checksumClasspath(String resourcePath) {
        try (var in = Thread.currentThread().getContextClassLoader().getResourceAsStream(resourcePath)) {
            if (in == null) {
                return "unavailable";
            }
            return checksum(in.readAllBytes());
        } catch (Exception ex) {
            return "unavailable";
        }
    }

    private static List<AbstentionCaseSignals> split(List<AbstentionCaseSignals> rows, String split) {
        List<AbstentionCaseSignals> out = new ArrayList<>();
        for (AbstentionCaseSignals row : rows) {
            if (split.equals(row.split())) {
                out.add(row);
            }
        }
        return out;
    }

    private static Double chooseDistance(List<AbstentionCaseSignals> calibration, StringBuilder note) {
        TreeSet<Double> thresholds = new TreeSet<>();
        for (double value = 0d; value <= 2.0001d; value += 0.05d) {
            thresholds.add(round4(value));
        }
        for (AbstentionCaseSignals row : calibration) {
            if (row.bestDistance() != null && Double.isFinite(row.bestDistance())) {
                thresholds.add(round4(row.bestDistance()));
            }
        }
        Double chosen = pick(calibration, thresholds, t -> s -> distance(s, t), note, "cosine");
        if (chosen == null) {
            note.append("No calibrated cosine threshold met the selection rule. ");
        }
        return chosen;
    }

    private static Double chooseMargin(List<AbstentionCaseSignals> calibration, StringBuilder note) {
        TreeSet<Double> thresholds = new TreeSet<>();
        for (double value = 0d; value <= 0.5d; value += 0.01d) {
            thresholds.add(round4(value));
        }
        for (AbstentionCaseSignals row : calibration) {
            if (row.embeddingMargin() != null && Double.isFinite(row.embeddingMargin())) {
                thresholds.add(round4(row.embeddingMargin()));
            }
        }
        Double chosen = pick(calibration, thresholds, t -> s -> marginAccept(s, t), note, "embedding margin");
        if (chosen == null) {
            note.append("No embedding-margin threshold met the selection rule. ");
        }
        return chosen;
    }

    private static double[] chooseCombinedEmbedding(List<AbstentionCaseSignals> calibration, StringBuilder note) {
        TreeSet<Double> distances = new TreeSet<>();
        TreeSet<Double> margins = new TreeSet<>();
        for (double value = 0.1d; value <= 0.6d; value += 0.05d) {
            distances.add(round4(value));
        }
        for (double value = 0d; value <= 0.2d; value += 0.02d) {
            margins.add(round4(value));
        }
        double[] best = null;
        double bestScore = Double.NEGATIVE_INFINITY;
        for (double distance : distances) {
            for (double margin : margins) {
                AbstentionMetrics.Summary summary = AbstentionMetrics.summarize(
                        apply(s -> combinedEmbedding(s, distance, margin), calibration));
                double score = selectionScore(summary);
                if (score > bestScore) {
                    bestScore = score;
                    best = new double[] {distance, margin};
                }
            }
        }
        if (best == null || bestScore == Double.NEGATIVE_INFINITY) {
            note.append("No combined embedding rule met the selection rule. ");
            return null;
        }
        note.append("Combined embedding parameters were selected on calibration only. ");
        return best;
    }

    private static Double chooseRerankFloor(List<AbstentionCaseSignals> calibration, StringBuilder note) {
        TreeSet<Double> thresholds = new TreeSet<>();
        for (AbstentionCaseSignals row : calibration) {
            if (row.bestRerankScore() != null && Double.isFinite(row.bestRerankScore())) {
                thresholds.add(round4(row.bestRerankScore()));
            }
        }
        Double chosen = pick(calibration, thresholds, t -> s -> rerankFloor(s, t), note, "rerank floor");
        if (chosen == null) {
            note.append("No rerank score floor met the selection rule. ");
        }
        return chosen;
    }

    private static Double chooseRerankMargin(List<AbstentionCaseSignals> calibration, StringBuilder note) {
        TreeSet<Double> thresholds = new TreeSet<>();
        for (double value = 0d; value <= 5d; value += 0.25d) {
            thresholds.add(round4(value));
        }
        for (AbstentionCaseSignals row : calibration) {
            if (row.rerankMargin() != null && Double.isFinite(row.rerankMargin())) {
                thresholds.add(round4(row.rerankMargin()));
            }
        }
        Double chosen = pick(calibration, thresholds, t -> s -> rerankMarginAccept(s, t), note, "rerank margin");
        if (chosen == null) {
            note.append("No rerank score margin met the selection rule. ");
        }
        return chosen;
    }

    private static double[] chooseCombinedAll(List<AbstentionCaseSignals> calibration, StringBuilder note) {
        TreeSet<Double> distances = new TreeSet<>();
        TreeSet<Double> scores = new TreeSet<>();
        for (double value = 0.1d; value <= 0.6d; value += 0.05d) {
            distances.add(round4(value));
        }
        for (AbstentionCaseSignals row : calibration) {
            if (row.bestRerankScore() != null && Double.isFinite(row.bestRerankScore())) {
                scores.add(round4(row.bestRerankScore()));
            }
        }
        if (scores.isEmpty()) {
            note.append("Combined embedding+rerank was skipped because rerank scores were missing. ");
            return null;
        }
        double[] best = null;
        double bestScore = Double.NEGATIVE_INFINITY;
        int checked = 0;
        for (double distance : distances) {
            for (double scoreFloor : scores) {
                AbstentionMetrics.Summary summary = AbstentionMetrics.summarize(
                        apply(s -> combinedAll(s, distance, scoreFloor), calibration));
                double score = selectionScore(summary);
                if (score > bestScore) {
                    bestScore = score;
                    best = new double[] {distance, scoreFloor};
                }
                checked++;
                if (checked > 400) {
                    break;
                }
            }
            if (checked > 400) {
                break;
            }
        }
        if (best == null || bestScore == Double.NEGATIVE_INFINITY) {
            note.append("No combined embedding+rerank rule met the selection rule. ");
            return null;
        }
        note.append("Combined embedding+rerank parameters were selected on calibration only. ");
        return best;
    }

    private static Double pick(
            List<AbstentionCaseSignals> calibration,
            TreeSet<Double> thresholds,
            Function<Double, Function<AbstentionCaseSignals, AbstentionMetrics.Decision>> factory,
            StringBuilder note,
            String label) {
        Double bestZeroFa = null;
        double bestZeroRecall = -1d;
        Double bestTradeoff = null;
        double bestTradeoffScore = Double.NEGATIVE_INFINITY;
        for (double threshold : thresholds) {
            AbstentionMetrics.Summary summary = AbstentionMetrics.summarize(
                    apply(factory.apply(threshold), calibration));
            double score = selectionScore(summary);
            if (summary.falseAcceptRate() != null && summary.falseAcceptRate() == 0d
                    && summary.acceptanceRecall() != null && summary.acceptanceRecall() > bestZeroRecall) {
                bestZeroRecall = summary.acceptanceRecall();
                bestZeroFa = threshold;
            }
            if (score > bestTradeoffScore) {
                bestTradeoffScore = score;
                bestTradeoff = threshold;
            }
        }
        if (bestZeroFa != null && bestZeroRecall >= 0.3d) {
            note.append("Selected ").append(label).append(" using zero false-accept and highest acceptance recall on calibration. ");
            return bestZeroFa;
        }
        if (bestTradeoff != null && bestTradeoffScore > Double.NEGATIVE_INFINITY) {
            note.append("Selected ").append(label).append(" using calibration trade-off score; zero-FA recall was too low. ");
            return bestTradeoff;
        }
        return null;
    }

    /**
     * Higher is better. Heavily penalises false accepts, then rewards acceptance recall
     * and recall@5 after abstention. Never uses validation or test.
     */
    private static double selectionScore(AbstentionMetrics.Summary summary) {
        if (summary.falseAcceptRate() == null) {
            return Double.NEGATIVE_INFINITY;
        }
        double fa = summary.falseAcceptRate();
        double acceptRecall = summary.acceptanceRecall() == null ? 0d : summary.acceptanceRecall();
        double recall5 = summary.recallAt5() == null ? 0d : summary.recallAt5();
        if (acceptRecall < 0.05d && fa == 0d) {
            return -10d + acceptRecall;
        }
        return (-5d * fa) + (2d * acceptRecall) + recall5;
    }

    private static List<AbstentionMetrics.Decision> apply(
            Function<AbstentionCaseSignals, AbstentionMetrics.Decision> decide,
            List<AbstentionCaseSignals> rows) {
        List<AbstentionMetrics.Decision> out = new ArrayList<>();
        for (AbstentionCaseSignals row : rows) {
            out.add(decide.apply(row));
        }
        return out;
    }

    private static List<AbstentionMetrics.Decision> apply(
            ConfiguredStrategy strategy, List<AbstentionCaseSignals> rows) {
        return apply(strategy.decide, rows);
    }

    private static AbstentionMetrics.Decision always(AbstentionCaseSignals signals, List<String> ids) {
        boolean accepted = ids != null && !ids.isEmpty();
        return new AbstentionMetrics.Decision(
                signals.caseId(), signals.split(), signals.hasRelevantLabel(),
                accepted, accepted ? ids : List.of(), signals.grades());
    }

    private static AbstentionMetrics.Decision distance(AbstentionCaseSignals signals, double maxDistance) {
        List<String> ids = signals.idsWithinDistance(maxDistance);
        return new AbstentionMetrics.Decision(
                signals.caseId(), signals.split(), signals.hasRelevantLabel(),
                !ids.isEmpty(), ids, signals.grades());
    }

    private static AbstentionMetrics.Decision marginAccept(AbstentionCaseSignals signals, double minMargin) {
        boolean accepted = signals.embeddingMargin() != null && signals.embeddingMargin() >= minMargin;
        return new AbstentionMetrics.Decision(
                signals.caseId(), signals.split(), signals.hasRelevantLabel(),
                accepted, accepted ? signals.baselineIds() : List.of(), signals.grades());
    }

    private static AbstentionMetrics.Decision combinedEmbedding(
            AbstentionCaseSignals signals, double maxDistance, double minMargin) {
        boolean accepted = signals.bestDistance() != null && signals.bestDistance() <= maxDistance
                && signals.embeddingMargin() != null && signals.embeddingMargin() >= minMargin;
        List<String> ids = accepted ? signals.idsWithinDistance(maxDistance) : List.of();
        return new AbstentionMetrics.Decision(
                signals.caseId(), signals.split(), signals.hasRelevantLabel(),
                accepted && !ids.isEmpty(), ids, signals.grades());
    }

    private static AbstentionMetrics.Decision rerankFloor(AbstentionCaseSignals signals, double minScore) {
        if (!signals.candidateSetMatches()) {
            return new AbstentionMetrics.Decision(
                    signals.caseId(), signals.split(), signals.hasRelevantLabel(),
                    false, List.of(), signals.grades());
        }
        List<String> ids = signals.idsAtOrAboveScore(minScore);
        return new AbstentionMetrics.Decision(
                signals.caseId(), signals.split(), signals.hasRelevantLabel(),
                !ids.isEmpty(), ids, signals.grades());
    }

    private static AbstentionMetrics.Decision rerankMarginAccept(
            AbstentionCaseSignals signals, double minMargin) {
        if (!signals.candidateSetMatches()) {
            return new AbstentionMetrics.Decision(
                    signals.caseId(), signals.split(), signals.hasRelevantLabel(),
                    false, List.of(), signals.grades());
        }
        boolean accepted = signals.rerankMargin() != null && signals.rerankMargin() >= minMargin;
        return new AbstentionMetrics.Decision(
                signals.caseId(), signals.split(), signals.hasRelevantLabel(),
                accepted, accepted ? signals.rerankedIds() : List.of(), signals.grades());
    }

    private static AbstentionMetrics.Decision combinedAll(
            AbstentionCaseSignals signals, double maxDistance, double minScore) {
        if (!signals.candidateSetMatches()) {
            return new AbstentionMetrics.Decision(
                    signals.caseId(), signals.split(), signals.hasRelevantLabel(),
                    false, List.of(), signals.grades());
        }
        boolean accepted = signals.bestDistance() != null && signals.bestDistance() <= maxDistance
                && signals.bestRerankScore() != null && signals.bestRerankScore() >= minScore;
        List<String> ids = accepted ? signals.idsAtOrAboveScore(minScore) : List.of();
        return new AbstentionMetrics.Decision(
                signals.caseId(), signals.split(), signals.hasRelevantLabel(),
                accepted && !ids.isEmpty(), ids, signals.grades());
    }

    private static ConfiguredStrategy configured(
            String id,
            String label,
            String formula,
            Map<String, Double> parameters,
            Function<AbstentionCaseSignals, AbstentionMetrics.Decision> decide) {
        return new ConfiguredStrategy(id, label, formula, parameters, decide);
    }

    private static double round4(double value) {
        return Math.round(value * 10000d) / 10000d;
    }

    private static final class ConfiguredStrategy {
        private final String id;
        private final String label;
        private final String formula;
        private final Map<String, Double> parameters;
        private final Function<AbstentionCaseSignals, AbstentionMetrics.Decision> decide;

        private ConfiguredStrategy(
                String id,
                String label,
                String formula,
                Map<String, Double> parameters,
                Function<AbstentionCaseSignals, AbstentionMetrics.Decision> decide) {
            this.id = id;
            this.label = label;
            this.formula = formula;
            this.parameters = parameters;
            this.decide = decide;
        }
    }
}
