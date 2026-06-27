package com.gabriele.spotifyai.infrastructure.adapter.ai;

import com.gabriele.spotifyai.application.port.out.AiClientPort;
import com.gabriele.spotifyai.domain.playlist.PlaylistIntent;
import com.gabriele.spotifyai.infrastructure.config.properties.AiProperties;
import com.gabriele.spotifyai.infrastructure.monitoring.ApplicationMetrics;
import com.gabriele.spotifyai.shared.exception.AiServiceException;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import com.gabriele.spotifyai.shared.config.FullApplicationOnly;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.stereotype.Component;

/**
 * OpenAI adapter implementing {@link AiClientPort}.
 *
 * <p>Uses Spring AI ChatClient with structured output mode.
 * Protected by circuit breaker and retry policies.
 */
@Slf4j
@FullApplicationOnly
@Component
@RequiredArgsConstructor
public class OpenAiAdapter implements AiClientPort {

    private final ChatClient chatClient;
    private final PromptTemplateProvider promptTemplateProvider;
    private final AiIntentExtractor aiIntentExtractor;
    private final AiProperties aiProperties;
    private final ApplicationMetrics applicationMetrics;

    @Override
    @CircuitBreaker(name = "openai", fallbackMethod = "extractIntentFallback")
    @Retry(name = "openai")
    public PlaylistIntent extractIntent(String prompt, String promptVersion) {
        log.info("Extracting playlist intent, promptVersion={}", promptVersion);
        // TODO: render prompt template, call ChatClient with structured output schema
        // TODO: pass response through aiIntentExtractor
        // TODO: record metrics via applicationMetrics
        return null;
    }

    @Override
    @CircuitBreaker(name = "openai")
    @Retry(name = "openai")
    public PlaylistIntent extractRefinementIntent(
            String existingContext, String refinementPrompt, String promptVersion) {
        log.info("Extracting refinement intent, promptVersion={}", promptVersion);
        // TODO: render refinement template with context + prompt
        return null;
    }

    /** Circuit breaker fallback — throws rather than returning degraded intent. */
    @SuppressWarnings("unused")
    private PlaylistIntent extractIntentFallback(String prompt, String promptVersion, Throwable t) {
        applicationMetrics.recordAiExtractionError();
        throw new AiServiceException("AI service unavailable", t);
    }
}
