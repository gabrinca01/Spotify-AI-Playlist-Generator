package com.gabriele.spotifyai.evaluation.dataset;

import com.gabriele.spotifyai.evaluation.model.EvalDataset;
import com.gabriele.spotifyai.evaluation.model.EvalTaskType;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("EvalDatasetLoader")
class EvalDatasetLoaderTest {

    private final EvalDatasetLoader loader = new EvalDatasetLoader();

    @Test
    void loadsClasspathDataset() {
        EvalDataset dataset = loader.loadClasspath("eval/datasets/intent-extraction-v1.json");
        assertThat(dataset.name()).isEqualTo("intent-extraction");
        assertThat(dataset.version()).isEqualTo("v1");
        assertThat(dataset.task()).isEqualTo(EvalTaskType.INTENT_EXTRACTION);
        assertThat(dataset.cases()).isNotEmpty();
        assertThat(dataset.cases()).allSatisfy(c -> assertThat(c.id()).isNotBlank());
    }

    @Test
    void loadsV2DatasetWithBroadCoverage() {
        EvalDataset dataset = loader.loadClasspath("eval/datasets/intent-extraction-v2.json");
        assertThat(dataset.version()).isEqualTo("v2");
        assertThat(dataset.cases()).hasSizeGreaterThanOrEqualTo(40);
        assertThat(dataset.cases()).anyMatch(c -> c.expectedBehavior().name().equals("CLARIFY"));
    }

    @Test
    void rejectsDuplicateIds() {
        String json = """
                {
                  "name": "x",
                  "version": "v1",
                  "task": "INTENT_EXTRACTION",
                  "cases": [
                    {
                      "id": "dup",
                      "category": "BASIC",
                      "difficulty": "EASY",
                      "input": { "prompt": "a" },
                      "expectedBehavior": "FAIL_CLOSED"
                    },
                    {
                      "id": "dup",
                      "category": "BASIC",
                      "difficulty": "EASY",
                      "input": { "prompt": "b" },
                      "expectedBehavior": "FAIL_CLOSED"
                    }
                  ]
                }
                """;
        assertThatThrownBy(() -> loader.load(
                        new java.io.ByteArrayInputStream(json.getBytes(StandardCharsets.UTF_8)), "inline"))
                .isInstanceOf(EvalDatasetException.class)
                .hasMessageContaining("Duplicate");
    }

    @Test
    void rejectsMissingExpectedForExtract() {
        String json = """
                {
                  "name": "x",
                  "version": "v1",
                  "task": "INTENT_EXTRACTION",
                  "cases": [
                    {
                      "id": "bad",
                      "category": "BASIC",
                      "difficulty": "EASY",
                      "input": { "prompt": "rock" },
                      "expectedBehavior": "EXTRACT"
                    }
                  ]
                }
                """;
        assertThatThrownBy(() -> loader.load(
                        new java.io.ByteArrayInputStream(json.getBytes(StandardCharsets.UTF_8)), "inline"))
                .isInstanceOf(EvalDatasetException.class)
                .hasMessageContaining("expected");
    }

    @Test
    void rejectsUnknownTask() {
        String json = """
                {
                  "name": "x",
                  "version": "v1",
                  "task": "CANDIDATE_RANKING",
                  "cases": []
                }
                """;
        assertThatThrownBy(() -> loader.load(
                        new java.io.ByteArrayInputStream(json.getBytes(StandardCharsets.UTF_8)), "inline"))
                .isInstanceOf(Exception.class);
    }
}
