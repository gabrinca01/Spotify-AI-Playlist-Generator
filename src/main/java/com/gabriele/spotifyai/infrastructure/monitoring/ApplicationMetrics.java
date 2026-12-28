package com.gabriele.spotifyai.infrastructure.monitoring;

import com.gabriele.spotifyai.application.dto.result.PreferenceRetrievalStatus;
import com.gabriele.spotifyai.application.port.out.AiSelectionObservabilityPort;
import com.gabriele.spotifyai.application.port.out.PreferenceFeedbackMetricsPort;
import com.gabriele.spotifyai.application.port.out.PreferenceIndexingMetricsPort;
import com.gabriele.spotifyai.application.port.out.PreferenceRetrievalMetricsPort;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.concurrent.TimeUnit;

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
 *   <li>{@code preference.feedback.submissions} — accepted feedback submissions</li>
 *   <li>{@code preference.feedback.satisfied} / {@code preference.feedback.unsatisfied}</li>
 *   <li>{@code preference.suggestions.created} / {@code confirmed} / {@code rejected}</li>
 * </ul>
 *
 * <p>Preference counters have no tags. Prometheus appends {@code _total} to counter names.
 *
 * <p>Exposed via Actuator /actuator/prometheus for Grafana dashboards.
 * Distributed tracing ready via Micrometer Tracing (Brave bridge).
 */
@Component
public class ApplicationMetrics implements AiSelectionObservabilityPort, PreferenceFeedbackMetricsPort,
        PreferenceIndexingMetricsPort, PreferenceRetrievalMetricsPort {

    private final Counter playlistGenerationSuccess;
    private final Counter playlistGenerationFailure;
    private final Timer playlistGenerationDuration;
    private final Counter spotifyRateLimitHits;
    private final Counter aiExtractionErrors;
    private final Timer aiExtractionDuration;
    private final MeterRegistry registry;

    public ApplicationMetrics(MeterRegistry registry) {
        this.registry = registry;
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

    public void recordToolCall(String toolName, boolean success) {
        Counter.builder("ai.tool.calls")
                .description("AI tool executions")
                .tag("tool", toolName == null ? "unknown" : toolName)
                .tag("status", success ? "success" : "failure")
                .register(registry)
                .increment();
    }

    public void recordToolDuration(String toolName, long nanos) {
        Timer.builder("ai.tool.duration")
                .description("AI tool execution duration")
                .tag("tool", toolName == null ? "unknown" : toolName)
                .register(registry)
                .record(nanos, java.util.concurrent.TimeUnit.NANOSECONDS);
    }

    public void recordAiOrchestrationCompleted() {
        Counter.builder("ai.orchestration.completed")
                .description("AI tool-calling orchestrations that finished")
                .register(registry)
                .increment();
    }

    public void recordAiOrchestrationIterations(int iterations) {
        Counter.builder("ai.orchestration.iterations")
                .description("AI tool-calling iterations used per orchestration")
                .register(registry)
                .increment(Math.max(0, iterations));
    }

    public void recordCandidateSelectionPresented(int count) {
        Counter.builder("ai.selection.candidates.presented")
                .description("Candidates presented to AI selection")
                .register(registry)
                .increment(Math.max(0, count));
    }

    public void recordCandidateSelectionAccepted(int count) {
        recordAccepted(count);
    }

    @Override
    public void recordAccepted(int count) {
        Counter.builder("ai.selection.candidates.accepted")
                .description("Candidates accepted after Java validation")
                .register(registry)
                .increment(Math.max(0, count));
    }

    public void recordCandidateSelectionRejected(int count) {
        recordRejected(count);
    }

    @Override
    public void recordRejected(int count) {
        Counter.builder("ai.selection.candidates.rejected")
                .description("AI-proposed IDs rejected by Java validation")
                .register(registry)
                .increment(Math.max(0, count));
    }

    public void recordCandidateSelectionSuccess() {
        Counter.builder("ai.selection.total")
                .tag("status", "success")
                .description("AI candidate selection outcomes")
                .register(registry)
                .increment();
    }

    public void recordCandidateSelectionFailure() {
        Counter.builder("ai.selection.total")
                .tag("status", "failure")
                .description("AI candidate selection outcomes")
                .register(registry)
                .increment();
    }

    public void recordCandidateSelectionFallback() {
        recordFallback();
    }

    @Override
    public void recordFallback() {
        Counter.builder("ai.selection.fallback")
                .description("Deterministic Java selection used after AI selection failed or was empty")
                .register(registry)
                .increment();
    }

    @Override
    public void recordSubmission(boolean satisfied) {
        increment("preference.feedback.submissions", "Accepted preference feedback submissions");
        if (satisfied) {
            increment("preference.feedback.satisfied", "Preference feedback submitted as satisfied");
        } else {
            increment("preference.feedback.unsatisfied", "Preference feedback submitted as unsatisfied");
        }
    }

    @Override
    public void recordSuggestionCreated() {
        increment("preference.suggestions.created", "Pending preference suggestions created");
    }

    @Override
    public void recordSuggestionConfirmed() {
        increment("preference.suggestions.confirmed", "Preference suggestions confirmed by the user");
    }

    @Override
    public void recordSuggestionRejected() {
        increment("preference.suggestions.rejected", "Preference suggestions rejected by the user");
    }

    @Override
    public void recordIndexed() {
        increment("preference.indexing.indexed", "Preference memories indexed");
    }

    @Override
    public void recordFailure() {
        increment("preference.indexing.failures", "Preference indexing attempts that failed");
    }

    @Override
    public void recordSkipped() {
        increment("preference.indexing.skipped", "Preference indexing polls that did not embed");
    }

    @Override
    public void recordRequeued() {
        increment("preference.indexing.requeued", "Failed preference memories returned to the queue");
    }

    @Override
    public void recordRecovered() {
        increment("preference.indexing.recovered", "Abandoned preference indexing claims recovered");
    }

    private void increment(String name, String description) {
        Counter.builder(name)
                .description(description)
                .register(registry)
                .increment();
    }

    public void recordCandidateSelectionDuration(long nanos) {
        Timer.builder("ai.selection.duration")
                .description("AI candidate selection duration")
                .register(registry)
                .record(nanos, TimeUnit.NANOSECONDS);
    }

    @Override
    public void recordRetrieval(String strategyId, PreferenceRetrievalStatus status, Duration total) {
        String strategy = sanitizeStrategy(strategyId);
        String outcome = status == null ? "unknown" : status.name();
        Counter.builder("preference.retrieval.total")
                .description("Preference retrieval outcomes")
                .tag("strategy", strategy)
                .tag("status", outcome)
                .register(registry)
                .increment();
        if (total != null) {
            Timer.builder("preference.retrieval.duration")
                    .description("Preference retrieval end-to-end duration")
                    .tag("strategy", strategy)
                    .register(registry)
                    .record(total.toNanos(), TimeUnit.NANOSECONDS);
        }
    }

    @Override
    public void recordEmbedding(Duration duration, boolean success) {
        Counter.builder("preference.embedding.total")
                .description("Preference embedding requests")
                .tag("status", success ? "success" : "failure")
                .register(registry)
                .increment();
        if (duration != null) {
            Timer.builder("preference.embedding.duration")
                    .description("Preference embedding duration")
                    .register(registry)
                    .record(duration.toNanos(), TimeUnit.NANOSECONDS);
        }
    }

    @Override
    public void recordVectorSearch(Duration duration, boolean success) {
        Counter.builder("preference.vector_search.total")
                .description("Preference vector search requests")
                .tag("status", success ? "success" : "failure")
                .register(registry)
                .increment();
        if (duration != null) {
            Timer.builder("preference.vector_search.duration")
                    .description("Preference vector search duration")
                    .register(registry)
                    .record(duration.toNanos(), TimeUnit.NANOSECONDS);
        }
    }

    @Override
    public void recordRerank(Duration duration, boolean success, int candidateCount) {
        Counter.builder("preference.rerank.total")
                .description("Preference rerank requests")
                .tag("status", success ? "success" : "failure")
                .register(registry)
                .increment();
        if (duration != null) {
            Timer.builder("preference.rerank.duration")
                    .description("Preference rerank duration")
                    .register(registry)
                    .record(duration.toNanos(), TimeUnit.NANOSECONDS);
        }
        if (candidateCount >= 0) {
            Counter.builder("preference.rerank.candidates")
                    .description("Preference rerank candidate count")
                    .register(registry)
                    .increment(candidateCount);
        }
    }

    @Override
    public void recordFallback(String strategyId) {
        Counter.builder("preference.retrieval.fallback")
                .description("Preference retrieval embedding-only fallback uses")
                .tag("strategy", sanitizeStrategy(strategyId))
                .register(registry)
                .increment();
    }

    @Override
    public void recordTimeout(String stage) {
        String bounded = stage == null || stage.isBlank() || "none".equals(stage) ? "unknown" : stage;
        if (!bounded.equals("embedding")
                && !bounded.equals("rerank")
                && !bounded.equals("overall")
                && !bounded.equals("vector_search")
                && !bounded.equals("unknown")) {
            bounded = "unknown";
        }
        Counter.builder("preference.retrieval.timeouts")
                .description("Preference retrieval timeouts by stage")
                .tag("stage", bounded)
                .register(registry)
                .increment();
    }

    private static String sanitizeStrategy(String strategyId) {
        if (strategyId == null || strategyId.isBlank()) {
            return "unknown";
        }
        String value = strategyId.trim();
        if (value.equals("embedding-only-v1") || value.equals("embedding-reranker-abstention-v1")) {
            return value;
        }
        return "other";
    }
}
