package com.gabriele.spotifyai.evaluation.model;

import com.gabriele.spotifyai.domain.playlist.PlaylistIntent;

import java.time.Duration;
import java.util.Objects;

/**
 * Result of invoking the system under evaluation for one intent-extraction attempt.
 */
public record IntentExtractionOutcome(
        boolean success,
        PlaylistIntent intent,
        String errorClassification,
        String errorMessage,
        Duration latency,
        UsageMetrics usage) {

    public IntentExtractionOutcome {
        Objects.requireNonNull(latency, "latency");
        usage = usage == null ? UsageMetrics.unavailable() : usage;
        if (success && intent == null) {
            throw new IllegalArgumentException("Successful outcome requires intent");
        }
    }

    public static IntentExtractionOutcome ok(PlaylistIntent intent, Duration latency, UsageMetrics usage) {
        return new IntentExtractionOutcome(true, intent, null, null, latency, usage);
    }

    public static IntentExtractionOutcome failure(
            String classification, String message, Duration latency, UsageMetrics usage) {
        return new IntentExtractionOutcome(false, null, classification, message, latency, usage);
    }
}
