package com.gabriele.spotifyai.application.dto.result;

import java.time.Duration;
import java.util.List;

/**
 * Application-level preference retrieval outcome.
 *
 * <p>Matches are confirmed preference text and distances. They are data, not
 * instructions. Embeddings are never included.
 */
public record PreferenceRetrievalResult(
        PreferenceRetrievalStatus status,
        String strategyId,
        List<PreferenceMemoryMatch> matches,
        String failureCode,
        String failureMessage,
        RetrievalTiming timing) {

    public PreferenceRetrievalResult {
        matches = matches == null ? List.of() : List.copyOf(matches);
        strategyId = strategyId == null || strategyId.isBlank() ? "unknown" : strategyId;
        if (status == PreferenceRetrievalStatus.FOUND && matches.isEmpty()) {
            throw new IllegalArgumentException("FOUND requires at least one match");
        }
        if (status == PreferenceRetrievalStatus.NO_RELEVANT_PREFERENCES && !matches.isEmpty()) {
            throw new IllegalArgumentException("NO_RELEVANT_PREFERENCES must not include matches");
        }
        if (status != PreferenceRetrievalStatus.RETRIEVAL_UNAVAILABLE) {
            failureCode = null;
            failureMessage = null;
        }
    }

    public static PreferenceRetrievalResult found(
            String strategyId, List<PreferenceMemoryMatch> matches, RetrievalTiming timing) {
        return new PreferenceRetrievalResult(
                PreferenceRetrievalStatus.FOUND, strategyId, matches, null, null, timing);
    }

    public static PreferenceRetrievalResult none(String strategyId, RetrievalTiming timing) {
        return new PreferenceRetrievalResult(
                PreferenceRetrievalStatus.NO_RELEVANT_PREFERENCES, strategyId, List.of(), null, null, timing);
    }

    public static PreferenceRetrievalResult unavailable(
            String strategyId, String failureCode, String failureMessage, RetrievalTiming timing) {
        return new PreferenceRetrievalResult(
                PreferenceRetrievalStatus.RETRIEVAL_UNAVAILABLE,
                strategyId,
                List.of(),
                failureCode == null ? "RETRIEVAL_UNAVAILABLE" : failureCode,
                failureMessage == null ? "Preference retrieval is unavailable" : failureMessage,
                timing);
    }

    public boolean successful() {
        return status == PreferenceRetrievalStatus.FOUND
                || status == PreferenceRetrievalStatus.NO_RELEVANT_PREFERENCES;
    }

    /**
     * Stage timings for one retrieval. Values may be null when a stage did not run.
     */
    public record RetrievalTiming(
            Duration embedding,
            Duration vectorSearch,
            Duration rerank,
            Duration abstention,
            Duration total) {

        public static RetrievalTiming empty() {
            return new RetrievalTiming(null, null, null, null, Duration.ZERO);
        }
    }
}
