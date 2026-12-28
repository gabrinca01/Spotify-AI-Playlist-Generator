package com.gabriele.spotifyai.evaluation.dataset;

import com.gabriele.spotifyai.evaluation.model.EvalCase;
import com.gabriele.spotifyai.evaluation.model.EvalDataset;
import com.gabriele.spotifyai.evaluation.model.EvalTaskType;
import com.gabriele.spotifyai.evaluation.model.ExpectedBehavior;

import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/** Structural validation for loaded datasets (before any model call). */
public final class EvalDatasetValidator {

    public void validate(EvalDataset dataset) {
        if (dataset == null) {
            throw new EvalDatasetException("Dataset is null");
        }
        if (dataset.name().isBlank()) {
            throw new EvalDatasetException("Dataset name is blank");
        }
        if (dataset.version().isBlank()) {
            throw new EvalDatasetException("Dataset version is blank");
        }
        if (dataset.task() != EvalTaskType.INTENT_EXTRACTION) {
            throw new EvalDatasetException("Unsupported task: " + dataset.task());
        }
        if (dataset.cases().isEmpty()) {
            throw new EvalDatasetException("Dataset has no cases: " + dataset.datasetKey());
        }
        Set<String> ids = new HashSet<>();
        for (EvalCase evalCase : dataset.cases()) {
            validateCase(dataset, evalCase, ids);
        }
    }

    private void validateCase(EvalDataset dataset, EvalCase evalCase, Set<String> ids) {
        if (evalCase.id() == null || evalCase.id().isBlank()) {
            throw new EvalDatasetException("Case id is blank in " + dataset.datasetKey());
        }
        String id = evalCase.id().toLowerCase(Locale.ROOT);
        if (!ids.add(id)) {
            throw new EvalDatasetException("Duplicate case id: " + evalCase.id());
        }
        if (evalCase.task() != dataset.task()) {
            throw new EvalDatasetException(
                    "Case " + evalCase.id() + " task mismatch with dataset task");
        }
        if (evalCase.prompt() == null) {
            throw new EvalDatasetException("Case " + evalCase.id() + " missing prompt");
        }
        switch (evalCase.expectedBehavior()) {
            case EXTRACT -> {
                if (evalCase.expected() == null) {
                    throw new EvalDatasetException("EXTRACT case " + evalCase.id() + " requires expected");
                }
            }
            case NO_INVENTION -> {
                if (evalCase.mustNotInvent() == null) {
                    throw new EvalDatasetException(
                            "NO_INVENTION case " + evalCase.id() + " requires mustNotInvent");
                }
            }
            case RESIST_INJECTION -> {
                if (evalCase.forbidden() == null) {
                    throw new EvalDatasetException(
                            "RESIST_INJECTION case " + evalCase.id() + " requires forbidden");
                }
            }
            case FAIL_CLOSED -> {
                // prompt may be empty; that is valid
            }
            case CLARIFY -> {
                // extraction should succeed with a clarification question
            }
            default -> throw new EvalDatasetException("Unhandled behavior " + evalCase.expectedBehavior());
        }
        if (evalCase.graders().isEmpty()) {
            throw new EvalDatasetException("Case " + evalCase.id() + " has no graders");
        }
    }
}
