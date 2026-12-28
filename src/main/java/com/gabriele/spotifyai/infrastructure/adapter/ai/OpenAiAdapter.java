package com.gabriele.spotifyai.infrastructure.adapter.ai;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.gabriele.spotifyai.application.port.out.AiClientPort;
import com.gabriele.spotifyai.domain.playlist.PlaylistIntent;
import com.gabriele.spotifyai.infrastructure.config.properties.AiProperties;
import com.gabriele.spotifyai.infrastructure.monitoring.ApplicationMetrics;
import com.gabriele.spotifyai.shared.config.FullApplicationOnly;
import com.gabriele.spotifyai.shared.exception.AiServiceException;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.stereotype.Component;

/**
 * OpenAI adapter implementing {@link AiClientPort}.
 */
@Slf4j
@FullApplicationOnly
@Component
@RequiredArgsConstructor
public class OpenAiAdapter implements AiClientPort {

    private final ChatClient chatClient;
    private final PromptTemplateProvider promptTemplateProvider;
    private final AiIntentExtractor aiIntentExtractor;
    private final ObjectMapper objectMapper;
    private final AiProperties aiProperties;
    private final ApplicationMetrics applicationMetrics;

    @Override
    @CircuitBreaker(name = "openai", fallbackMethod = "extractIntentFallback")
    @Retry(name = "openai")
    public PlaylistIntent extractIntent(String prompt, String promptVersion) {
        String version = promptVersion == null || promptVersion.isBlank()
                ? aiProperties.getPromptVersion()
                : promptVersion;
        log.info("Extracting playlist intent, promptVersion={}, promptLength={}",
                version, prompt == null ? 0 : prompt.length());

        String template = promptTemplateProvider.getIntentExtractionTemplate(version);
        String rendered = promptTemplateProvider.render(template, prompt);
        try {
            String raw = chatClient.prompt()
                    .user(rendered)
                    .call()
                    .content();
            log.info("OpenAI intent raw response: {}", raw);
            JsonNode json = objectMapper.readTree(stripCodeFences(raw));
            PlaylistIntent intent = aiIntentExtractor.extract(json).withOriginalPrompt(prompt);
            log.info("Extracted intent: title='{}' artists={} maxTracks={}",
                    intent.getTitle(), intent.getArtists(), intent.getMaxTracks());
            return intent;
        } catch (AiServiceException ex) {
            applicationMetrics.recordAiExtractionError();
            throw ex;
        } catch (Exception ex) {
            applicationMetrics.recordAiExtractionError();
            throw new AiServiceException("Failed to extract playlist intent from OpenAI", ex);
        }
    }

    @Override
    @CircuitBreaker(name = "openai")
    @Retry(name = "openai")
    public PlaylistIntent extractRefinementIntent(
            String existingContext, String refinementPrompt, String promptVersion) {
        log.info("Extracting refinement intent, promptVersion={}", promptVersion);
        throw new AiServiceException("Playlist refinement is not implemented yet");
    }

    @SuppressWarnings("unused")
    private PlaylistIntent extractIntentFallback(String prompt, String promptVersion, Throwable t) {
        applicationMetrics.recordAiExtractionError();
        throw new AiServiceException("AI service unavailable", t);
    }

    static String stripCodeFences(String raw) {
        if (raw == null) {
            return "";
        }
        String trimmed = raw.trim();
        if (trimmed.startsWith("```")) {
            int firstNewline = trimmed.indexOf('\n');
            int lastFence = trimmed.lastIndexOf("```");
            if (firstNewline > 0 && lastFence > firstNewline) {
                return trimmed.substring(firstNewline + 1, lastFence).trim();
            }
        }
        return trimmed;
    }
}
