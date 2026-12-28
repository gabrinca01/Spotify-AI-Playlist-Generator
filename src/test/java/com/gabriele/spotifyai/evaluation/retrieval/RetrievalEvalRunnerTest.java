package com.gabriele.spotifyai.evaluation.retrieval;

import com.gabriele.spotifyai.evaluation.dataset.RetrievalEvalDatasetLoader;
import com.gabriele.spotifyai.evaluation.report.RetrievalJsonReportWriter;
import com.gabriele.spotifyai.evaluation.report.RetrievalMarkdownReportWriter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("Retrieval evaluation runner")
class RetrievalEvalRunnerTest {

    @TempDir
    Path reports;

    @Test
    @DisplayName("shouldLoadTheSyntheticDatasetWithoutCallingAProvider")
    void shouldLoadTheSyntheticDatasetWithoutCallingAProvider() {
        RetrievalEvalDataset dataset = new RetrievalEvalDatasetLoader()
                .loadClasspath("eval/datasets/preference-retrieval-v1.json");

        assertThat(dataset.version()).isEqualTo("v1");
        assertThat(dataset.cases()).hasSizeBetween(20, 30);
        assertThat(dataset.cases()).extracting(RetrievalEvalCase::category)
                .contains("paraphrase", "mood", "genre", "restriction", "ambiguous", "unrelated");
        assertThat(dataset.cases()).anyMatch(evalCase ->
                evalCase.memories().stream().noneMatch(RetrievalEvalMemory::relevant));
        assertThat(dataset.cases()).anyMatch(evalCase -> {
            Set<Integer> grades = evalCase.memories().stream()
                    .map(RetrievalEvalMemory::grade).collect(Collectors.toSet());
            return grades.containsAll(Set.of(1, 2, 3));
        });
        assertThat(dataset.cases()).allSatisfy(evalCase ->
                assertThat(evalCase.query().toLowerCase()).doesNotContain("spotify"));
        assertThat(dataset.cases()).allSatisfy(evalCase ->
                assertThat(evalCase.memories()).allSatisfy(memory ->
                        assertThat(memory.content().toLowerCase()).doesNotContain("spotify")));
        Map<String, Set<Integer>> gradesByText = new HashMap<>();
        for (RetrievalEvalCase evalCase : dataset.cases()) {
            for (RetrievalEvalMemory memory : evalCase.memories()) {
                gradesByText.computeIfAbsent(memory.content(), key -> new HashSet<>()).add(memory.grade());
            }
        }
        assertThat(gradesByText.values()).anyMatch(grades ->
                grades.contains(0) && grades.stream().anyMatch(grade -> grade >= 1));
    }

    @Test
    @DisplayName("shouldLoadTheSplitDatasetWithoutCallingAProvider")
    void shouldLoadTheSplitDatasetWithoutCallingAProvider() {
        RetrievalEvalDataset dataset = new RetrievalEvalDatasetLoader()
                .loadClasspath("eval/datasets/preference-retrieval-v2.json");

        assertThat(dataset.version()).isEqualTo("v2");
        assertThat(dataset.cases()).allSatisfy(evalCase ->
                assertThat(evalCase.memories()).hasSizeBetween(20, 50));
        assertThat(dataset.cases()).extracting(RetrievalEvalCase::split)
                .containsOnly("calibration", "validation");
        RetrievalEvalDataset v3 = new RetrievalEvalDatasetLoader()
                .loadClasspath("eval/datasets/preference-retrieval-v3.json");
        assertThat(v3.version()).isEqualTo("v3");
        assertThat(v3.cases()).hasSize(120);
        assertThat(v3.cases()).extracting(RetrievalEvalCase::split)
                .containsOnly("calibration", "validation", "test");
        for (String split : java.util.List.of("calibration", "validation")) {
            java.util.List<RetrievalEvalCase> side = dataset.cases().stream()
                    .filter(evalCase -> split.equals(evalCase.split())).toList();
            assertThat(side).extracting(RetrievalEvalCase::category)
                    .contains("paraphrase", "mood", "genre", "restriction", "ambiguous", "unrelated");
            assertThat(side).anyMatch(evalCase ->
                    evalCase.memories().stream().noneMatch(RetrievalEvalMemory::relevant));
            assertThat(side).anyMatch(evalCase ->
                    evalCase.memories().stream().anyMatch(RetrievalEvalMemory::relevant));
        }
        assertThat(dataset.cases()).extracting(RetrievalEvalCase::query)
                .anyMatch(query -> query.toLowerCase().contains("train trip"))
                .anyMatch(query -> query.toLowerCase().contains("cook"))
                .anyMatch(query -> query.toLowerCase().contains("professional"))
                .anyMatch(query -> query.toLowerCase().contains("plants"));
        assertThat(dataset.cases()).allSatisfy(evalCase -> {
            assertThat(evalCase.query().toLowerCase()).doesNotContain("spotify");
            assertThat(evalCase.memories()).allSatisfy(memory ->
                    assertThat(memory.content().toLowerCase()).doesNotContain("spotify"));
        });
    }

    @Test
    @DisplayName("shouldScoreAScriptedRankingWithoutClaimingSemanticQuality")
    void shouldScoreAScriptedRankingWithoutClaimingSemanticQuality() throws Exception {
        RetrievalEvalDataset dataset = dataset();
        RetrievalEvalRunner runner = new RetrievalEvalRunner((evalCase, limit) -> {
            if ("missing".equals(evalCase.id())) {
                throw new IllegalStateException("provider unavailable");
            }
            List<String> ranked = evalCase.memories().stream()
                    .filter(RetrievalEvalMemory::relevant)
                    .map(RetrievalEvalMemory::id)
                    .limit(limit)
                    .toList();
            return RetrievalQueryResult.labels(ranked, Duration.ofMillis(12));
        });

        RetrievalEvalReport report = runner.run(dataset, "scripted", "none", 0, false);

        assertThat(report.semanticVectors()).isFalse();
        assertThat(report.completed()).isFalse();
        assertThat(report.unavailableReason()).contains("provider unavailable");
        assertThat(report.cases()).hasSize(3);
        assertThat(report.cases().get(2).error()).contains("provider unavailable");
        assertThat(report.metrics().get("precision@5")).isEqualTo(2d / 5d);
        assertThat(report.metrics().get("recall@5")).isEqualTo(1d);
        assertThat(report.metrics().get("mrr")).isEqualTo(1d);
        assertThat(report.scoredCases()).isEqualTo(1);
        assertThat(report.undefinedCases()).isEqualTo(1);
        assertThat(report.failedCases()).isEqualTo(1);
        assertThat(report.cases().get(2).precisionAt5()).isNull();
        assertThat(report.cases().get(2).latencyMillis()).isNull();
        assertThat(report.latency().averageMillis()).isEqualTo(12d);
        Path json = new RetrievalJsonReportWriter().write(report, reports);
        Path markdown = new RetrievalMarkdownReportWriter().write(report, reports);
        String jsonText = Files.readString(json);
        assertThat(jsonText).contains("\"datasetVersion\" : \"v1\"");
        assertThat(jsonText).contains("\"embeddingModel\" : \"none\"");
        assertThat(jsonText).contains("\"semanticVectors\" : false");
        assertThat(jsonText).contains("\"completed\" : false");
        assertThat(jsonText).doesNotContain("I enjoy energetic music when exercising.");
        String markdownText = Files.readString(markdown);
        assertThat(markdownText).contains("not semantic-quality");
        assertThat(markdownText).contains("Total cases: 3");
        assertThat(markdownText).contains("Scored cases: 1");
        assertThat(markdownText).contains("Undefined cases: 1");
        assertThat(markdownText).contains("Failed cases: 1");
        assertThat(markdownText).contains("Completed: false");
        assertThat(markdownText).doesNotContain("Completed semantic-quality");
    }

    @Test
    @DisplayName("shouldScoreAnEmptyRankingAsZeroAndSkipAQueryWithNoRelevantLabel")
    void shouldScoreAnEmptyRankingAsZeroAndSkipAQueryWithNoRelevantLabel() {
        RetrievalEvalDataset dataset = new RetrievalEvalDataset("Preference retrieval", "v1", "fixture", List.of(
                new RetrievalEvalCase("empty", "paraphrase", "workout", List.of(
                        new RetrievalEvalMemory("a", "I enjoy energetic music when exercising.", 3, "matches"))),
                new RetrievalEvalCase("none", "unrelated", "cooking", List.of(
                        new RetrievalEvalMemory("b", "I enjoy small-combo jazz in a quiet room.", 0, "not cooking")))));
        RetrievalEvalReport report = new RetrievalEvalRunner(
                (evalCase, limit) -> RetrievalQueryResult.labels(List.of(), Duration.ofMillis(8)))
                .run(dataset, "scripted", "none", 0, false);

        assertThat(report.completed()).isTrue();
        assertThat(report.semanticVectors()).isFalse();
        assertThat(report.cases().get(0).precisionAt5()).isZero();
        assertThat(report.cases().get(0).recallAt5()).isZero();
        assertThat(report.cases().get(0).reciprocalRank()).isZero();
        assertThat(report.cases().get(0).ndcgAt5()).isZero();
        assertThat(report.cases().get(1).precisionAt5()).isNull();
        assertThat(report.scoredCases()).isEqualTo(1);
        assertThat(report.undefinedCases()).isEqualTo(1);
        assertThat(report.metrics().get("precision@5")).isZero();
    }

    @Test
    @DisplayName("shouldNotDescribeAFailedProviderRunAsACompletedQualityMeasurement")
    void shouldNotDescribeAFailedProviderRunAsACompletedQualityMeasurement() throws Exception {
        RetrievalEvalReport report = new RetrievalEvalRunner(
                (evalCase, limit) -> {
                    throw new IllegalStateException("Embedding provider rejected the API key");
                })
                .run(dataset(), "openai", "text-embedding-3-small", 1536, true);

        assertThat(report.semanticVectors()).isTrue();
        assertThat(report.completed()).isFalse();
        assertThat(report.embeddingModel()).isEqualTo("text-embedding-3-small");
        assertThat(report.datasetVersion()).isEqualTo("v1");
        assertThat(report.cases()).hasSize(1);
        assertThat(report.metrics()).isEmpty();
        String markdown = Files.readString(new RetrievalMarkdownReportWriter().write(report, reports));
        assertThat(markdown).contains("did not finish");
        assertThat(markdown).contains("not a completed semantic evaluation");
        assertThat(markdown).contains("Embedding provider rejected the API key");
        assertThat(markdown).contains("Total cases: 1");
        assertThat(markdown).contains("Scored cases: 0");
        assertThat(markdown).contains("Failed cases: 1");
        assertThat(markdown).contains("Completed: false");
        assertThat(markdown).doesNotContain("Semantic-quality measurements");
        assertThat(markdown).doesNotContain("1 scored");
    }

    @Test
    @DisplayName("shouldKeepJsonAndMarkdownAgreedWhenTheFirstCaseFails")
    void shouldKeepJsonAndMarkdownAgreedWhenTheFirstCaseFails() throws Exception {
        RetrievalEvalReport report = new RetrievalEvalRunner(
                (evalCase, limit) -> {
                    throw new IllegalStateException("Evaluation repository does not count memories");
                })
                .run(new RetrievalEvalDataset("Preference retrieval", "v1", "fixture", List.of(
                        new RetrievalEvalCase("paraphrase-workout", "paraphrase", "workout", List.of(
                                new RetrievalEvalMemory("a", "I enjoy energetic music when exercising.", 3, "matches"))))),
                        "ollama", "bge-m3", 1024, true);

        assertThat(report.completed()).isFalse();
        assertThat(report.semanticVectors()).isTrue();
        assertThat(report.totalCases()).isEqualTo(1);
        assertThat(report.scoredCases()).isZero();
        assertThat(report.undefinedCases()).isZero();
        assertThat(report.failedCases()).isEqualTo(1);
        assertThat(report.cases()).singleElement().satisfies(result -> {
            assertThat(result.caseId()).isEqualTo("paraphrase-workout");
            assertThat(result.error()).isEqualTo("Evaluation repository does not count memories");
            assertThat(result.precisionAt5()).isNull();
            assertThat(result.latencyMillis()).isNull();
        });
        assertThat(report.metrics()).isEmpty();

        String json = Files.readString(new RetrievalJsonReportWriter().write(report, reports));
        String markdown = Files.readString(new RetrievalMarkdownReportWriter().write(report, reports));
        assertThat(json).contains("\"totalCases\" : 1");
        assertThat(json).contains("\"scoredCases\" : 0");
        assertThat(json).contains("\"undefinedCases\" : 0");
        assertThat(json).contains("\"failedCases\" : 1");
        assertThat(json).contains("\"completed\" : false");
        assertThat(json).contains("\"semanticVectors\" : true");
        assertThat(json).doesNotContain("I enjoy energetic music when exercising.");
        assertThat(markdown).contains("Total cases: 1");
        assertThat(markdown).contains("Scored cases: 0");
        assertThat(markdown).contains("Undefined cases: 0");
        assertThat(markdown).contains("Failed cases: 1");
        assertThat(markdown).contains("Completed: false");
        assertThat(markdown).contains("not a completed semantic evaluation");
        assertThat(markdown).doesNotContain("1 scored");
        assertThat(markdown).doesNotContain("Completed semantic-quality");
    }

    @Test
    @DisplayName("shouldRecordTheObservedModelWithoutCallingItAScriptedQualityScore")
    void shouldRecordTheObservedModelWithoutCallingItAScriptedQualityScore() throws Exception {
        AtomicReference<String> model = new AtomicReference<>("text-embedding-3-small");
        AtomicInteger dimensions = new AtomicInteger(1536);
        RetrievalEvalReport report = new RetrievalEvalRunner((evalCase, limit) -> {
            model.set("bge-m3");
            dimensions.set(1024);
            return RetrievalQueryResult.labels(List.of("a"), Duration.ofMillis(4));
        }).run(new RetrievalEvalDataset("Preference retrieval", "v1", "fixture", List.of(
                new RetrievalEvalCase("ranked", "paraphrase", "workout", List.of(
                        new RetrievalEvalMemory("a", "I enjoy energetic music when exercising.", 3, "matches"))))),
                () -> "ollama", model::get, dimensions::get, false);

        assertThat(report.embeddingProvider()).isEqualTo("ollama");
        assertThat(report.embeddingModel()).isEqualTo("bge-m3");
        assertThat(report.embeddingDimensions()).isEqualTo(1024);
        assertThat(report.semanticVectors()).isFalse();
        String markdown = Files.readString(new RetrievalMarkdownReportWriter().write(report, reports));
        assertThat(markdown).contains("not semantic-quality");
        assertThat(markdown).doesNotContain("Completed semantic-quality");
    }

    @Test
    @DisplayName("shouldRecordCosineDistanceAndRequestTheWholeCaseCorpus")
    void shouldRecordCosineDistanceAndRequestTheWholeCaseCorpus() {
        AtomicInteger requested = new AtomicInteger();
        List<RetrievalEvalMemory> memories = new java.util.ArrayList<>();
        for (int i = 0; i < 24; i++) {
            memories.add(new RetrievalEvalMemory("m" + i, "Synthetic preference " + i, i == 0 ? 3 : 0, "labelled"));
        }
        RetrievalEvalReport report = new RetrievalEvalRunner((evalCase, limit) -> {
            requested.set(limit);
            return new RetrievalQueryResult(List.of(
                    new RetrievalHit("m0", 0.20d),
                    new RetrievalHit("m1", 0.80d)), java.time.Duration.ofMillis(6));
        }).run(new RetrievalEvalDataset("Preference retrieval", "v2", "fixture", List.of(
                new RetrievalEvalCase("large", "paraphrase", "workout", memories))),
                "scripted", "none", 0, false);

        assertThat(requested).hasValue(24);
        RetrievalCaseResult result = report.cases().get(0);
        assertThat(result.retrievedCount()).isEqualTo(2);
        assertThat(result.nearestDistance()).isEqualTo(0.20d);
        assertThat(result.nearestRelevantDistance()).isEqualTo(0.20d);
        assertThat(result.nearestIrrelevantDistance()).isEqualTo(0.80d);
        assertThat(result.retrieved().get(0).rank()).isEqualTo(1);
        assertThat(result.retrieved().get(0).grade()).isEqualTo(3);
        assertThat(report.semanticVectors()).isFalse();
    }

    private static RetrievalEvalDataset dataset() {
        return new RetrievalEvalDataset("Preference retrieval", "v1", "fixture", List.of(
                new RetrievalEvalCase("ranked", "paraphrase", "workout", List.of(
                        new RetrievalEvalMemory("a", "I enjoy energetic music when exercising.", 3, "matches"),
                        new RetrievalEvalMemory("b", "I prefer upbeat songs at the gym.", 2, "paraphrase"),
                        new RetrievalEvalMemory("c", "I like quiet piano while reading.", 0, "unrelated"))),
                new RetrievalEvalCase("unlabelled", "unrelated", "cooking", List.of(
                        new RetrievalEvalMemory("d", "I enjoy small-combo jazz in a quiet room.", 0, "not cooking"))),
                new RetrievalEvalCase("missing", "mood", "sad", List.of(
                        new RetrievalEvalMemory("e", "I like melancholic and atmospheric music.", 3, "matches")))));
    }
}
