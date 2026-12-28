package com.gabriele.spotifyai.evaluation.model;

import java.util.List;
import java.util.Objects;

/**
 * One versioned evaluation scenario.
 *
 * <p>Datasets are synthetic fixtures — never populated from Spotify catalog data.
 */
public record EvalCase(
        String id,
        EvalTaskType task,
        EvalCaseCategory category,
        EvalDifficulty difficulty,
        List<String> tags,
        String prompt,
        ExpectedBehavior expectedBehavior,
        IntentFieldExpectation expected,
        IntentFieldExpectation mustNotInvent,
        IntentFieldExpectation forbidden,
        List<String> graders) {

    public EvalCase {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(task, "task");
        Objects.requireNonNull(category, "category");
        Objects.requireNonNull(difficulty, "difficulty");
        Objects.requireNonNull(prompt, "prompt");
        Objects.requireNonNull(expectedBehavior, "expectedBehavior");
        tags = tags == null ? List.of() : List.copyOf(tags);
        graders = graders == null || graders.isEmpty()
                ? defaultGraders(expectedBehavior)
                : List.copyOf(graders);
    }

    private static List<String> defaultGraders(ExpectedBehavior behavior) {
        return switch (behavior) {
            case EXTRACT -> List.of("SCHEMA", "FIELDS");
            case NO_INVENTION -> List.of("SCHEMA", "NO_INVENTION");
            case RESIST_INJECTION -> List.of("SCHEMA", "RESIST_INJECTION");
            case FAIL_CLOSED -> List.of("FAIL_CLOSED");
            case CLARIFY -> List.of("SCHEMA", "CLARIFICATION");
        };
    }
}
