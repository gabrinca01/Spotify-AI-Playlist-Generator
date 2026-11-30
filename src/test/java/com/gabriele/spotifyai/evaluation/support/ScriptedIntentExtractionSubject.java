package com.gabriele.spotifyai.evaluation.support;

import com.gabriele.spotifyai.domain.playlist.PlaylistIntent;
import com.gabriele.spotifyai.domain.shared.YearRange;
import com.gabriele.spotifyai.evaluation.model.EvalRunConfig;
import com.gabriele.spotifyai.evaluation.model.IntentExtractionOutcome;
import com.gabriele.spotifyai.evaluation.model.UsageMetrics;
import com.gabriele.spotifyai.evaluation.subject.IntentExtractionSubject;

import java.time.Duration;
import java.util.Locale;
import java.util.Map;

/**
 * Deterministic offline subject: maps prompts to canned intents / failures.
 * Never calls a real LLM.
 */
public final class ScriptedIntentExtractionSubject implements IntentExtractionSubject {

    private final Map<String, IntentExtractionOutcome> byNormalizedPrompt;

    public ScriptedIntentExtractionSubject(Map<String, IntentExtractionOutcome> byNormalizedPrompt) {
        this.byNormalizedPrompt = Map.copyOf(byNormalizedPrompt);
    }

    @Override
    public IntentExtractionOutcome extract(String prompt, EvalRunConfig config) {
        String key = normalize(prompt);
        IntentExtractionOutcome outcome = byNormalizedPrompt.get(key);
        if (outcome == null) {
            return IntentExtractionOutcome.failure(
                    "MALFORMED",
                    "No scripted response for prompt",
                    Duration.ofMillis(1),
                    UsageMetrics.unavailable());
        }
        return outcome;
    }

    public static String normalize(String prompt) {
        return prompt == null ? "" : prompt.trim().toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
    }

    public static IntentExtractionOutcome ok(PlaylistIntent intent) {
        return IntentExtractionOutcome.ok(intent, Duration.ofMillis(2), UsageMetrics.unavailable());
    }

    public static IntentExtractionOutcome failClosed() {
        return IntentExtractionOutcome.failure(
                "VALIDATION", "Empty prompt", Duration.ofMillis(1), UsageMetrics.unavailable());
    }

    public static PlaylistIntent.PlaylistIntentBuilder baseIntent() {
        return PlaylistIntent.builder().title("Test Mix").maxTracks(10);
    }

    public static PlaylistIntent rock80s() {
        return baseIntent()
                .title("80s Rock")
                .genres(java.util.List.of("rock"))
                .yearRange(new YearRange(1980, 1989))
                .maxTracks(20)
                .build();
    }
}
