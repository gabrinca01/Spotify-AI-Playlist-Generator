package com.gabriele.spotifyai.evaluation.subject;

import com.gabriele.spotifyai.application.port.out.AiClientPort;
import com.gabriele.spotifyai.domain.playlist.PlaylistIntent;
import com.gabriele.spotifyai.evaluation.model.EvalRunConfig;
import com.gabriele.spotifyai.evaluation.model.IntentExtractionOutcome;
import com.gabriele.spotifyai.evaluation.model.UsageMetrics;
import com.gabriele.spotifyai.shared.exception.AiServiceException;

import java.time.Duration;
import java.time.Instant;
import java.util.Objects;

/**
 * Bridges production {@link AiClientPort} into the evaluation harness.
 *
 * <p>Keeps Spring AI types out of the evaluation core — only the application port is used.
 * Token usage is currently unavailable from the port (explicit {@link UsageMetrics#unavailable()}).
 */
public final class AiClientPortIntentExtractionSubject implements IntentExtractionSubject {

    private final AiClientPort aiClientPort;

    public AiClientPortIntentExtractionSubject(AiClientPort aiClientPort) {
        this.aiClientPort = Objects.requireNonNull(aiClientPort);
    }

    @Override
    public IntentExtractionOutcome extract(String prompt, EvalRunConfig config) {
        Instant start = Instant.now();
        try {
            PlaylistIntent intent = aiClientPort.extractIntent(prompt, config.promptVersion());
            return IntentExtractionOutcome.ok(
                    intent, Duration.between(start, Instant.now()), UsageMetrics.unavailable());
        } catch (AiServiceException ex) {
            return IntentExtractionOutcome.failure(
                    "AI_SERVICE",
                    ex.getMessage(),
                    Duration.between(start, Instant.now()),
                    UsageMetrics.unavailable());
        } catch (RuntimeException ex) {
            return IntentExtractionOutcome.failure(
                    "PROVIDER_ERROR",
                    ex.getMessage(),
                    Duration.between(start, Instant.now()),
                    UsageMetrics.unavailable());
        }
    }
}
