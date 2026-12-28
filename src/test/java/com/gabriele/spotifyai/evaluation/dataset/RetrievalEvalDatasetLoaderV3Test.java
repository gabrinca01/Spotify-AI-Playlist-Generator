package com.gabriele.spotifyai.evaluation.dataset;

import com.gabriele.spotifyai.evaluation.retrieval.RetrievalEvalCase;
import com.gabriele.spotifyai.evaluation.retrieval.RetrievalEvalDataset;
import com.gabriele.spotifyai.evaluation.retrieval.RetrievalEvalMemory;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("Retrieval dataset loader v3")
class RetrievalEvalDatasetLoaderV3Test {

    private final RetrievalEvalDatasetLoader loader = new RetrievalEvalDatasetLoader();

    @Test
    @DisplayName("shouldLoadDatasetV3WithThreeSplitsAndExactCorpusSizes")
    void shouldLoadDatasetV3WithThreeSplitsAndExactCorpusSizes() {
        RetrievalEvalDataset dataset = loader.loadClasspath("eval/datasets/preference-retrieval-v3.json");

        assertThat(dataset.version()).isEqualTo("v3");
        assertThat(dataset.cases()).hasSize(120);
        assertThat(dataset.cases()).allSatisfy(evalCase -> {
            assertThat(evalCase.memories()).hasSize(24);
            assertThat(evalCase.split()).isIn("calibration", "validation", "test");
            assertThat(evalCase.query().toLowerCase()).doesNotContain("spotify");
            assertThat(evalCase.memories()).allSatisfy(memory ->
                    assertThat(memory.content().toLowerCase()).doesNotContain("spotify"));
        });
        Map<String, Long> splits = dataset.cases().stream()
                .collect(Collectors.groupingBy(RetrievalEvalCase::split, Collectors.counting()));
        assertThat(splits).containsEntry("calibration", 60L)
                .containsEntry("validation", 30L)
                .containsEntry("test", 30L);
        Map<String, Long> categories = dataset.cases().stream()
                .collect(Collectors.groupingBy(RetrievalEvalCase::category, Collectors.counting()));
        assertThat(categories)
                .containsEntry("paraphrase", 20L)
                .containsEntry("mood", 15L)
                .containsEntry("genre", 15L)
                .containsEntry("restriction", 15L)
                .containsEntry("ambiguous", 15L)
                .containsEntry("hard-negative", 20L)
                .containsEntry("unrelated", 20L);
        assertThat(dataset.cases())
                .filteredOn(evalCase -> "unrelated".equals(evalCase.category())
                        || "hard-negative".equals(evalCase.category()))
                .allSatisfy(evalCase -> assertThat(evalCase.hasRelevantMemory()).isFalse());
        assertThat(dataset.cases())
                .filteredOn(evalCase -> !"unrelated".equals(evalCase.category())
                        && !"hard-negative".equals(evalCase.category()))
                .allSatisfy(evalCase -> assertThat(evalCase.hasRelevantMemory()).isTrue());
    }

    @Test
    @DisplayName("shouldKeepV1AndV2Loadable")
    void shouldKeepV1AndV2Loadable() {
        assertThat(loader.loadClasspath("eval/datasets/preference-retrieval-v1.json").version()).isEqualTo("v1");
        assertThat(loader.loadClasspath("eval/datasets/preference-retrieval-v2.json").version()).isEqualTo("v2");
    }

    @Test
    @DisplayName("shouldRejectV3WithoutATestSplit")
    void shouldRejectV3WithoutATestSplit() {
        String json = """
                {
                  "name": "Preference retrieval",
                  "version": "v3",
                  "description": "bad",
                  "cases": [
                    {
                      "id": "only-cal",
                      "split": "calibration",
                      "category": "paraphrase",
                      "query": "Music for studying.",
                      "memories": %s
                    }
                  ]
                }
                """.formatted(memoriesJson(true));
        assertThatThrownBy(() -> loader.load(
                new java.io.ByteArrayInputStream(json.getBytes(StandardCharsets.UTF_8)), "inline"))
                .isInstanceOf(EvalDatasetException.class)
                .hasMessageContaining("validation");
    }

    @Test
    @DisplayName("shouldRejectNoMatchCasesWithRelevantMemories")
    void shouldRejectNoMatchCasesWithRelevantMemories() {
        String json = """
                {
                  "name": "Preference retrieval",
                  "version": "v3",
                  "description": "bad",
                  "cases": [
                    {
                      "id": "bad-unrelated",
                      "split": "calibration",
                      "category": "unrelated",
                      "query": "What should I cook tonight?",
                      "memories": %s
                    },
                    {
                      "id": "ok-val",
                      "split": "validation",
                      "category": "paraphrase",
                      "query": "Music for studying.",
                      "memories": %s
                    },
                    {
                      "id": "ok-test",
                      "split": "test",
                      "category": "paraphrase",
                      "query": "Music for a quiet evening.",
                      "memories": %s
                    }
                  ]
                }
                """.formatted(memoriesJson(true), memoriesJson(true), memoriesJson(true));
        assertThatThrownBy(() -> loader.load(
                new java.io.ByteArrayInputStream(json.getBytes(StandardCharsets.UTF_8)), "inline"))
                .isInstanceOf(EvalDatasetException.class)
                .hasMessageContaining("No-match");
    }

    private static String memoriesJson(boolean relevant) {
        StringBuilder text = new StringBuilder("[");
        for (int i = 0; i < 24; i++) {
            if (i > 0) {
                text.append(',');
            }
            int grade = relevant && i == 0 ? 3 : 0;
            text.append("{\"id\":\"m").append(i)
                    .append("\",\"content\":\"Synthetic preference memory number ")
                    .append(i)
                    .append(" for this case.\",\"grade\":")
                    .append(grade)
                    .append(",\"explanation\":\"labelled\"}");
        }
        return text.append(']').toString();
    }
}
