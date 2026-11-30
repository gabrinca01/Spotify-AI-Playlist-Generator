package com.gabriele.spotifyai.evaluation.model;

import java.util.Map;
import java.util.Objects;

/** Outcome of a single grader for one case (or one repetition). */
public record GradeResult(
        String graderName,
        boolean passed,
        double score,
        String explanation,
        Map<String, Double> fieldScores) {

    public GradeResult {
        Objects.requireNonNull(graderName, "graderName");
        explanation = explanation == null ? "" : explanation;
        fieldScores = fieldScores == null ? Map.of() : Map.copyOf(fieldScores);
        if (score < 0.0 || score > 1.0) {
            throw new IllegalArgumentException("score must be in [0,1], got " + score);
        }
    }

    public static GradeResult pass(String graderName, String explanation) {
        return new GradeResult(graderName, true, 1.0, explanation, Map.of());
    }

    public static GradeResult pass(String graderName, double score, String explanation, Map<String, Double> fieldScores) {
        return new GradeResult(graderName, score >= 1.0, score, explanation, fieldScores);
    }

    public static GradeResult fail(String graderName, String explanation) {
        return new GradeResult(graderName, false, 0.0, explanation, Map.of());
    }

    public static GradeResult fail(String graderName, double score, String explanation, Map<String, Double> fieldScores) {
        return new GradeResult(graderName, false, score, explanation, fieldScores);
    }
}
