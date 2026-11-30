package com.gabriele.spotifyai.infrastructure.adapter.ai;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.gabriele.spotifyai.application.dto.tool.TrackSearchToolRequest;
import com.gabriele.spotifyai.application.tool.AiToolDispatcher;
import com.gabriele.spotifyai.application.tool.AiToolExecutionContext;
import com.gabriele.spotifyai.application.tool.SearchSpotifyTracksTool;
import com.gabriele.spotifyai.domain.playlist.PlaylistIntent;
import com.gabriele.spotifyai.domain.user.OAuthToken;
import com.gabriele.spotifyai.infrastructure.config.properties.AiProperties;
import com.gabriele.spotifyai.infrastructure.monitoring.ApplicationMetrics;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.ai.chat.client.ChatClient;

import java.time.Instant;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
@DisplayName("SpringAiPlannerAdapter")
class SpringAiPlannerAdapterTest {

    @Mock private ChatClient chatClient;
    @Mock private PromptTemplateProvider promptTemplateProvider;
    @Mock private AiToolDispatcher aiToolDispatcher;
    @Mock private ApplicationMetrics applicationMetrics;

    private SpringAiPlannerAdapter adapter;

    @BeforeEach
    void setUp() {
        AiProperties properties = new AiProperties();
        properties.setMaxToolIterations(6);
        adapter = new SpringAiPlannerAdapter(
                chatClient,
                promptTemplateProvider,
                aiToolDispatcher,
                new ObjectMapper(),
                properties,
                applicationMetrics);
    }

    @Test
    void shouldSearchFromIntentWhenLlmDoesNotCallTools() {
        PlaylistIntent intent = PlaylistIntent.builder()
                .title("MJ & Queen Mix")
                .artists(List.of("Michael Jackson", "Queen"))
                .maxTracks(2)
                .build();
        AiToolExecutionContext context = new AiToolExecutionContext(
                new OAuthToken("access", "refresh", Instant.now().plusSeconds(60), "Bearer"),
                "corr-fb",
                6);

        adapter.searchFromIntent(intent, context);

        verify(aiToolDispatcher, times(2)).dispatch(
                eq(SearchSpotifyTracksTool.NAME), any(TrackSearchToolRequest.class), eq(context));
    }
}
