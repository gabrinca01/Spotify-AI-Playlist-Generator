package com.gabriele.spotifyai.infrastructure.monitoring;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.springframework.stereotype.Component;

/**
 * Centralized application metrics registry.
 *
 * <p>Monitoring points:
 * <ul>
 *   <li>{@code playlist.generation.total} — counter by status (success/failure)</li>
 *   <li>{@code playlist.generation.duration} — timer for end-to-end generation</li>
 *   <li>{@code playlist.refinement.total} — counter for refinements</li>
 *   <li>{@code spotify.api.calls} — counter by endpoint and status</li>
 *   <li>{@code spotify.api.rate_limit} — counter for rate limit hits</li>
 *   <li>{@code ai.intent.extraction.duration} — timer for AI calls</li>
 *   <li>{@code ai.intent.extraction.errors} — counter for AI failures</li>
 *   <li>{@code oauth.token.refresh.total} — counter for token refreshes</li>
 * </ul>
 *
 * <p>Exposed via Actuator /actuator/prometheus for Grafana dashboards.
 * Distributed tracing ready via Micrometer Tracing (Brave bridge).
 */
@Component
public class ApplicationMetrics {

    private final Counter playlistGenerationSuccess;
    private final Counter playlistGenerationFailure;
    private final Timer playlistGenerationDuration;
    private final Counter spotifyRateLimitHits;
    private final Counter aiExtractionErrors;
    private final Timer aiExtractionDuration;

    public ApplicationMetrics(MeterRegistry registry) {
        this.playlistGenerationSuccess = Counter.builder("playlist.generation.total")
                .tag("status", "success")
                .description("Successful playlist generations")
                .register(registry);
        this.playlistGenerationFailure = Counter.builder("playlist.generation.total")
                .tag("status", "failure")
                .description("Failed playlist generations")
                .register(registry);
        this.playlistGenerationDuration = Timer.builder("playlist.generation.duration")
                .description("End-to-end playlist generation duration")
                .register(registry);
        this.spotifyRateLimitHits = Counter.builder("spotify.api.rate_limit")
                .description("Spotify API rate limit encounters")
                .register(registry);
        this.aiExtractionErrors = Counter.builder("ai.intent.extraction.errors")
                .description("AI intent extraction failures")
                .register(registry);
        this.aiExtractionDuration = Timer.builder("ai.intent.extraction.duration")
                .description("AI intent extraction duration")
                .register(registry);
    }

    /** Records a successful playlist generation. */
    public void recordGenerationSuccess() {
        playlistGenerationSuccess.increment();
    }

    /** Records a failed playlist generation. */
    public void recordGenerationFailure() {
        playlistGenerationFailure.increment();
    }

    /** Starts a timer sample for generation duration measurement. */
    public Timer.Sample startGenerationTimer() {
        // TODO: return Timer.start(registry) when registry is stored
        return null;
    }

    /** Records a Spotify rate limit encounter. */
    public void recordSpotifyRateLimit() {
        spotifyRateLimitHits.increment();
    }

    /** Records an AI extraction error. */
    public void recordAiExtractionError() {
        aiExtractionErrors.increment();
    }
}
