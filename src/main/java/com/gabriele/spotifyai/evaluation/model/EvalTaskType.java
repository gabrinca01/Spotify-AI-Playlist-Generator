package com.gabriele.spotifyai.evaluation.model;

/**
 * Supported evaluation tasks for v1.
 *
 * <p>Only {@link #INTENT_EXTRACTION} is implemented. Candidate ranking against Spotify
 * catalog metadata is intentionally excluded (Developer Policy / compliance).
 */
public enum EvalTaskType {
    INTENT_EXTRACTION
}
