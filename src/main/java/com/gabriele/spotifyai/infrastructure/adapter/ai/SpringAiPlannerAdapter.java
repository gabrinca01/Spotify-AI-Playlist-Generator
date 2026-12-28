package com.gabriele.spotifyai.infrastructure.adapter.ai;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.gabriele.spotifyai.application.dto.result.PlaylistPlanningResult;
import com.gabriele.spotifyai.application.dto.tool.AddTracksToolRequest;
import com.gabriele.spotifyai.application.dto.tool.AddTracksToolResult;
import com.gabriele.spotifyai.application.dto.tool.CreatePlaylistToolRequest;
import com.gabriele.spotifyai.application.dto.tool.CreatePlaylistToolResult;
import com.gabriele.spotifyai.application.dto.tool.TrackSearchToolRequest;
import com.gabriele.spotifyai.application.dto.tool.TrackSearchToolResult;
import com.gabriele.spotifyai.application.port.out.AiPlannerPort;
import com.gabriele.spotifyai.application.tool.AddTracksToPlaylistTool;
import com.gabriele.spotifyai.application.tool.AiToolDispatcher;
import com.gabriele.spotifyai.application.tool.AiToolExecutionContext;
import com.gabriele.spotifyai.application.tool.CreateSpotifyPlaylistTool;
import com.gabriele.spotifyai.application.tool.PlaylistIntentSearchMapper;
import com.gabriele.spotifyai.application.tool.SearchSpotifyTracksTool;
import com.gabriele.spotifyai.domain.playlist.PlaylistIntent;
import com.gabriele.spotifyai.domain.user.OAuthToken;
import com.gabriele.spotifyai.domain.user.UserId;
import com.gabriele.spotifyai.infrastructure.config.properties.AiProperties;
import com.gabriele.spotifyai.infrastructure.monitoring.ApplicationMetrics;
import com.gabriele.spotifyai.shared.config.FullApplicationOnly;
import com.gabriele.spotifyai.shared.exception.AiServiceException;
import com.gabriele.spotifyai.shared.exception.BusinessException;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.model.function.FunctionCallbackWrapper;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Spring AI implementation of {@link AiPlannerPort}.
 *
 * <p>Playlist generation no longer uses this planner to choose mandatory searches
 * or to create playlists. The adapter remains available for tool-calling experiments
 * and still registers {@code search_spotify_tracks}, {@code create_spotify_playlist},
 * and {@code add_tracks_to_playlist}. The ChatClient never receives an HTTP client
 * for Spotify; tool arguments go through {@link AiToolDispatcher}.
 *
 * <p>Playlist IDs created during the call are stored on {@link AiToolExecutionContext}
 * (request-scoped), not in conversation text or global state.
 */
@Slf4j
@FullApplicationOnly
@Component
@RequiredArgsConstructor
public class SpringAiPlannerAdapter implements AiPlannerPort {

    private final ChatClient chatClient;
    private final PromptTemplateProvider promptTemplateProvider;
    private final AiToolDispatcher aiToolDispatcher;
    private final ObjectMapper objectMapper;
    private final AiProperties aiProperties;
    private final ApplicationMetrics applicationMetrics;

    @Override
    @CircuitBreaker(name = "openai", fallbackMethod = "planPlaylistFallback")
    public PlaylistPlanningResult planPlaylist(
            String prompt,
            PlaylistIntent intent,
            UserId ownerId,
            OAuthToken token,
            String correlationId) {
        log.info(
                "AI request started: planner, promptLength={}, correlationId={}",
                prompt == null ? 0 : prompt.length(),
                correlationId);

        AiToolExecutionContext context = new AiToolExecutionContext(
                token, ownerId, correlationId, aiProperties.getMaxToolIterations());
        try {
            invokePlanner(prompt, intent, context);
        } catch (BusinessException ex) {
            throw ex;
        } catch (Exception ex) {
            log.warn("AI planner chat failed, falling back to intent-backed search: {}", ex.getMessage());
        }

        if (context.createdPlaylist() == null && context.collectedTracks().isEmpty()) {
            log.info("Planner produced no tool tracks; running intent-backed search, correlationId={}",
                    correlationId);
            searchFromIntent(intent, context);
        }

        log.info(
                "AI orchestration completed: toolCalls={} tracks={} playlistCreated={} correlationId={}",
                context.iterations(),
                context.collectedTracks().size(),
                context.createdPlaylist() != null,
                correlationId);
        applicationMetrics.recordAiOrchestrationCompleted();
        applicationMetrics.recordAiOrchestrationIterations(context.iterations());
        return new PlaylistPlanningResult(
                context.createdPlaylist(),
                context.collectedTracks(),
                context.diagnostics());
    }

    @SuppressWarnings("unused")
    private PlaylistPlanningResult planPlaylistFallback(
            String prompt,
            PlaylistIntent intent,
            UserId ownerId,
            OAuthToken token,
            String correlationId,
            Throwable t) {
        log.warn("AI planner circuit open; intent-backed search, correlationId={}", correlationId);
        AiToolExecutionContext context = new AiToolExecutionContext(
                token, ownerId, correlationId, aiProperties.getMaxToolIterations());
        searchFromIntent(intent, context);
        applicationMetrics.recordAiOrchestrationCompleted();
        applicationMetrics.recordAiOrchestrationIterations(context.iterations());
        return new PlaylistPlanningResult(null, context.collectedTracks(), context.diagnostics());
    }

    private void invokePlanner(String prompt, PlaylistIntent intent, AiToolExecutionContext context) {
        String template = promptTemplateProvider.getToolPlanningTemplate(aiProperties.getPromptVersion());
        String intentJson = toIntentJson(intent);
        String rendered = promptTemplateProvider.renderPlanning(template, prompt, intentJson);

        var searchCallback = FunctionCallbackWrapper.builder((TrackSearchToolRequest request) ->
                        executeTool(SearchSpotifyTracksTool.NAME, request, context, TrackSearchToolResult.class))
                .withName(SearchSpotifyTracksTool.NAME)
                .withDescription(SearchSpotifyTracksTool.DESCRIPTION)
                .withInputType(TrackSearchToolRequest.class)
                .build();

        var createCallback = FunctionCallbackWrapper.builder((CreatePlaylistToolRequest request) ->
                        executeTool(CreateSpotifyPlaylistTool.NAME, request, context, CreatePlaylistToolResult.class))
                .withName(CreateSpotifyPlaylistTool.NAME)
                .withDescription(CreateSpotifyPlaylistTool.DESCRIPTION)
                .withInputType(CreatePlaylistToolRequest.class)
                .build();

        var addCallback = FunctionCallbackWrapper.builder((AddTracksToolRequest request) ->
                        executeTool(AddTracksToPlaylistTool.NAME, request, context, AddTracksToolResult.class))
                .withName(AddTracksToPlaylistTool.NAME)
                .withDescription(AddTracksToPlaylistTool.DESCRIPTION)
                .withInputType(AddTracksToolRequest.class)
                .build();

        OpenAiChatOptions options = OpenAiChatOptions.builder()
                .withFunctionCallbacks(List.of(searchCallback, createCallback, addCallback))
                .build();

        int timeoutSeconds = Math.max(5, aiProperties.getToolTimeoutSeconds());
        try {
            java.util.concurrent.CompletableFuture
                    .runAsync(() -> chatClient.prompt()
                            .user(rendered)
                            .options(options)
                            .call()
                            .content())
                    .get(timeoutSeconds, TimeUnit.SECONDS);
        } catch (TimeoutException ex) {
            throw new AiServiceException("AI tool planning timed out after %d seconds".formatted(timeoutSeconds), ex);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new AiServiceException("AI tool planning interrupted", ex);
        } catch (ExecutionException ex) {
            Throwable cause = ex.getCause() == null ? ex : ex.getCause();
            if (cause instanceof RuntimeException runtime) {
                throw runtime;
            }
            throw new AiServiceException("AI tool planning failed", cause);
        }
    }

    private <T> T executeTool(
            String toolName, Object request, AiToolExecutionContext context, Class<T> resultType) {
        long started = System.nanoTime();
        try {
            Object result = aiToolDispatcher.dispatch(toolName, request, context);
            applicationMetrics.recordToolCall(toolName, true);
            applicationMetrics.recordToolDuration(toolName, System.nanoTime() - started);
            return resultType.cast(result);
        } catch (RuntimeException ex) {
            applicationMetrics.recordToolCall(toolName, false);
            applicationMetrics.recordToolDuration(toolName, System.nanoTime() - started);
            throw ex;
        }
    }

    void searchFromIntent(PlaylistIntent intent, AiToolExecutionContext context) {
        for (TrackSearchToolRequest request : PlaylistIntentSearchMapper.from(intent)) {
            aiToolDispatcher.dispatch(SearchSpotifyTracksTool.NAME, request, context);
        }
        expandInspirationArtists(intent, context);
    }

    private void expandInspirationArtists(PlaylistIntent intent, AiToolExecutionContext context) {
        if (intent.getInspirationTracks().isEmpty()) {
            return;
        }
        LinkedHashMap<String, Boolean> artists = new LinkedHashMap<>();
        for (var track : context.collectedTracks()) {
            if (track.getName() == null || track.getArtist() == null) {
                continue;
            }
            boolean inspiration = intent.getInspirationTracks().stream()
                    .anyMatch(name -> track.getName().toLowerCase().contains(name.toLowerCase()));
            if (inspiration) {
                artists.putIfAbsent(track.getArtist(), Boolean.TRUE);
            }
        }
        for (String artist : artists.keySet()) {
            aiToolDispatcher.dispatch(
                    SearchSpotifyTracksTool.NAME,
                    new TrackSearchToolRequest(artist, null, null, null, null, null, null, intent.getMaxTracks()),
                    context);
        }
    }

    private String toIntentJson(PlaylistIntent intent) {
        try {
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("schemaVersion", intent.getSchemaVersion());
            payload.put("title", intent.getTitle());
            payload.put("description", intent.getDescription());
            payload.put("concept", intent.getConcept());
            payload.put("occasion", intent.getOccasion());
            payload.put("artists", intent.getArtists());
            payload.put("requiredArtists", intent.getRequiredArtists());
            payload.put("preferredArtists", intent.getPreferredArtists());
            payload.put("excludedArtists", intent.getExcludedArtists());
            payload.put("requiredTracks", intent.getRequiredTracks());
            payload.put("excludedTracks", intent.getExcludedTracks());
            payload.put("inspirationTracks", intent.getInspirationTracks());
            payload.put("albums", intent.getAlbums());
            payload.put("genres", intent.getGenres());
            payload.put("moods", intent.getMoods());
            payload.put("maxTracks", intent.getMaxTracks());
            payload.put("minTracks", intent.getMinTracks());
            payload.put("exactTrackCount", intent.requiresExactTrackCount());
            payload.put("hardConstraints", intent.getHardConstraints());
            payload.put("softPreferences", intent.getSoftPreferences());
            payload.put("unsupportedCriteria", intent.getUnsupportedCriteria());
            payload.put("languages", intent.getLanguages());
            payload.put("excludedVersions", intent.getExcludedVersions());
            payload.put("preferredVersions", intent.getPreferredVersions());
            payload.put("maxTracksPerArtist", intent.getMaxTracksPerArtist());
            payload.put("minTracksPerRequiredArtist", intent.getMinTracksPerRequiredArtist());
            payload.put("avoidExplicit", intent.getAvoidExplicit());
            payload.put("originalPrompt", intent.getOriginalPrompt());
            payload.put("maxTrackDurationMinutes", intent.getMaxTrackDurationMinutes());
            payload.put("avoidConsecutiveSameArtist", intent.getAvoidConsecutiveSameArtist());
            payload.put("startWith", intent.getStartWith());
            payload.put("endWith", intent.getEndWith());
            if (intent.getYearRange() != null) {
                payload.put("yearFrom", intent.getYearRange().startYear());
                payload.put("yearTo", intent.getYearRange().endYear());
            }
            if (intent.getDurationConstraint() != null) {
                payload.put("durationMinutes", intent.getDurationConstraint().minutes());
                payload.put("durationMode", intent.getDurationMode());
            }
            return objectMapper.writeValueAsString(payload);
        } catch (Exception ex) {
            return "{\"title\":\"" + intent.getTitle() + "\"}";
        }
    }
}
