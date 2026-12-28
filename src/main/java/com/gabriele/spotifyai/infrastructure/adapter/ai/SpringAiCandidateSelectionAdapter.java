package com.gabriele.spotifyai.infrastructure.adapter.ai;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.gabriele.spotifyai.application.dto.result.AiTrackSelectionProposal;
import com.gabriele.spotifyai.application.dto.tool.CandidateTrackView;
import com.gabriele.spotifyai.application.port.out.AiCandidateSelectionPort;
import com.gabriele.spotifyai.domain.playlist.PlaylistIntent;
import com.gabriele.spotifyai.infrastructure.config.properties.AiProperties;
import com.gabriele.spotifyai.infrastructure.monitoring.ApplicationMetrics;
import com.gabriele.spotifyai.shared.config.FullApplicationOnly;
import com.gabriele.spotifyai.shared.exception.AiServiceException;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Spring AI implementation of {@link AiCandidateSelectionPort}.
 *
 * <p>Uses structured JSON (not free-form text). Application code never sees ChatClient types.
 */
@Slf4j
@FullApplicationOnly
@Component
@RequiredArgsConstructor
public class SpringAiCandidateSelectionAdapter implements AiCandidateSelectionPort {

    private final ChatClient chatClient;
    private final PromptTemplateProvider promptTemplateProvider;
    private final ObjectMapper objectMapper;
    private final AiProperties aiProperties;
    private final ApplicationMetrics applicationMetrics;

    @Override
    @CircuitBreaker(name = "openai", fallbackMethod = "proposeSelectionFallback")
    public AiTrackSelectionProposal proposeSelection(
            String userPrompt,
            PlaylistIntent intent,
            List<CandidateTrackView> candidates,
            int requestedTrackCount,
            String correlationId) {
        if (candidates == null || candidates.isEmpty()) {
            return new AiTrackSelectionProposal(List.of());
        }

        log.info(
                "AI candidate selection started: candidates={}, requested={}, correlationId={}",
                candidates.size(),
                requestedTrackCount,
                correlationId);
        applicationMetrics.recordCandidateSelectionPresented(candidates.size());

        long started = System.nanoTime();
        try {
            String template = promptTemplateProvider.getCandidateSelectionTemplate(aiProperties.getPromptVersion());
            String rendered = promptTemplateProvider.renderCandidateSelection(
                    template,
                    userPrompt,
                    toIntentJson(intent),
                    objectMapper.writeValueAsString(candidates),
                    requestedTrackCount);

            int timeoutSeconds = Math.max(5, aiProperties.getToolTimeoutSeconds());
            String raw = java.util.concurrent.CompletableFuture
                    .supplyAsync(() -> chatClient.prompt()
                            .user(rendered)
                            .call()
                            .content())
                    .get(timeoutSeconds, TimeUnit.SECONDS);

            AiTrackSelectionProposal proposal = parseProposal(raw);
            applicationMetrics.recordCandidateSelectionDuration(System.nanoTime() - started);
            applicationMetrics.recordCandidateSelectionSuccess();
            log.info(
                    "AI candidate selection completed: proposed={}, correlationId={}",
                    proposal.selectedTrackIds().size(),
                    correlationId);
            return proposal;
        } catch (TimeoutException ex) {
            applicationMetrics.recordCandidateSelectionFailure();
            throw new AiServiceException(
                    "AI candidate selection timed out after %d seconds"
                            .formatted(Math.max(5, aiProperties.getToolTimeoutSeconds())),
                    ex);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            applicationMetrics.recordCandidateSelectionFailure();
            throw new AiServiceException("AI candidate selection interrupted", ex);
        } catch (ExecutionException ex) {
            applicationMetrics.recordCandidateSelectionFailure();
            Throwable cause = ex.getCause() == null ? ex : ex.getCause();
            if (cause instanceof RuntimeException runtime) {
                throw runtime;
            }
            throw new AiServiceException("AI candidate selection failed", cause);
        } catch (AiServiceException ex) {
            applicationMetrics.recordCandidateSelectionFailure();
            throw ex;
        } catch (Exception ex) {
            applicationMetrics.recordCandidateSelectionFailure();
            throw new AiServiceException("AI candidate selection failed", ex);
        }
    }

    @SuppressWarnings("unused")
    private AiTrackSelectionProposal proposeSelectionFallback(
            String userPrompt,
            PlaylistIntent intent,
            List<CandidateTrackView> candidates,
            int requestedTrackCount,
            String correlationId,
            Throwable t) {
        log.warn("AI candidate selection circuit open; empty proposal, correlationId={}", correlationId);
        applicationMetrics.recordCandidateSelectionFailure();
        return new AiTrackSelectionProposal(List.of());
    }

    AiTrackSelectionProposal parseProposal(String raw) {
        try {
            JsonNode root = objectMapper.readTree(OpenAiAdapter.stripCodeFences(raw));
            JsonNode idsNode = root.path("selectedTrackIds");
            if (!idsNode.isArray()) {
                throw new AiServiceException("AI selection missing selectedTrackIds array");
            }
            List<String> ids = new ArrayList<>();
            for (JsonNode item : idsNode) {
                if (item != null && item.isTextual() && !item.asText().isBlank()) {
                    ids.add(item.asText().trim());
                }
            }
            return new AiTrackSelectionProposal(ids);
        } catch (AiServiceException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new AiServiceException("Failed to parse AI track selection JSON", ex);
        }
    }

    private String toIntentJson(PlaylistIntent intent) {
        try {
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("title", intent.getTitle());
            payload.put("artists", intent.getArtists());
            payload.put("requiredArtists", intent.getRequiredArtists());
            payload.put("preferredArtists", intent.getPreferredArtists());
            payload.put("excludedArtists", intent.getExcludedArtists());
            payload.put("requiredTracks", intent.getRequiredTracks());
            payload.put("excludedTracks", intent.getExcludedTracks());
            payload.put("inspirationTracks", intent.getInspirationTracks());
            payload.put("genres", intent.getGenres());
            payload.put("moods", intent.getMoods());
            payload.put("languages", intent.getLanguages());
            payload.put("excludedVersions", intent.getExcludedVersions());
            payload.put("preferredVersions", intent.getPreferredVersions());
            payload.put("maxTracks", intent.getMaxTracks());
            payload.put("exactTrackCount", intent.requiresExactTrackCount());
            payload.put("hardConstraints", intent.getHardConstraints());
            payload.put("softPreferences", intent.getSoftPreferences());
            payload.put("maxTracksPerArtist", intent.getMaxTracksPerArtist());
            payload.put("minTracksPerRequiredArtist", intent.getMinTracksPerRequiredArtist());
            payload.put("avoidExplicit", intent.getAvoidExplicit());
            payload.put("avoidConsecutiveSameArtist", intent.getAvoidConsecutiveSameArtist());
            payload.put("popularityPreference", intent.getPopularityPreference());
            payload.put("startWith", intent.getStartWith());
            payload.put("endWith", intent.getEndWith());
            if (intent.getYearRange() != null) {
                payload.put("yearFrom", intent.getYearRange().startYear());
                payload.put("yearTo", intent.getYearRange().endYear());
            }
            return objectMapper.writeValueAsString(payload);
        } catch (Exception ex) {
            return "{\"title\":\"" + intent.getTitle() + "\"}";
        }
    }
}
