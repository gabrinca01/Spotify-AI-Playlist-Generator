package com.gabriele.spotifyai.application.tool;

import com.gabriele.spotifyai.application.dto.tool.AddTracksToolRequest;
import com.gabriele.spotifyai.application.dto.tool.CreatePlaylistToolRequest;
import com.gabriele.spotifyai.application.dto.tool.TrackSearchToolRequest;
import com.gabriele.spotifyai.domain.user.OAuthToken;
import com.gabriele.spotifyai.shared.exception.AiServiceException;
import com.gabriele.spotifyai.shared.exception.ValidationException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("AiToolDispatcher")
class AiToolDispatcherTest {

    private RecordingTool searchTool;
    private RecordingTool createTool;
    private RecordingTool addTool;
    private AiToolDispatcher dispatcher;
    private AiToolExecutionContext context;

    @BeforeEach
    void setUp() {
        searchTool = new RecordingTool(SearchSpotifyTracksTool.NAME, TrackSearchToolRequest.class);
        createTool = new RecordingTool(CreateSpotifyPlaylistTool.NAME, CreatePlaylistToolRequest.class);
        addTool = new RecordingTool(AddTracksToPlaylistTool.NAME, AddTracksToolRequest.class);
        dispatcher = new AiToolDispatcher(List.of(searchTool, createTool, addTool));
        context = new AiToolExecutionContext(
                new OAuthToken("access", "refresh", Instant.now().plusSeconds(3600), "Bearer"),
                "corr-1",
                3);
    }

    @Test
    void shouldRegisterSearchCreateAndAddTools() {
        dispatcher.dispatch(
                SearchSpotifyTracksTool.NAME,
                new TrackSearchToolRequest("Queen", null, null, null, null, null, 5),
                context);
        dispatcher.dispatch(
                CreateSpotifyPlaylistTool.NAME,
                new CreatePlaylistToolRequest("Best 80s Rock", null),
                context);
        dispatcher.dispatch(
                AddTracksToPlaylistTool.NAME,
                new AddTracksToolRequest("pl1", List.of("4uLU6hMCjMI75M1A2tKUQC")),
                context);

        assertThat(searchTool.invocations).isEqualTo(1);
        assertThat(createTool.invocations).isEqualTo(1);
        assertThat(addTool.invocations).isEqualTo(1);
    }

    @Test
    void shouldRejectUnknownTool() {
        assertThatThrownBy(() -> dispatcher.dispatch("delete_user_library", new TrackSearchToolRequest(
                "Queen", null, null, null, null, null, 5), context))
                .isInstanceOf(ValidationException.class)
                .hasMessageContaining("Unknown tool");
    }

    @Test
    void shouldRejectMalformedArguments() {
        assertThatThrownBy(() -> dispatcher.dispatch(
                CreateSpotifyPlaylistTool.NAME,
                new TrackSearchToolRequest("Queen", null, null, null, null, null, 5),
                context))
                .isInstanceOf(ValidationException.class)
                .hasMessageContaining("Invalid arguments");
    }

    @Test
    void shouldDispatchSearchTool() {
        TrackSearchToolRequest request = new TrackSearchToolRequest(
                "Radiohead", null, null, null, 1990, 1999, 15);

        Object result = dispatcher.dispatch(SearchSpotifyTracksTool.NAME, request, context);

        assertThat(result).isEqualTo("ok");
        assertThat(searchTool.lastArguments).isSameAs(request);
        assertThat(context.iterations()).isEqualTo(1);
    }

    @Test
    void shouldRejectWhenMaximumIterationsExceeded() {
        TrackSearchToolRequest request = new TrackSearchToolRequest("Queen", null, null, null, null, null, 5);
        dispatcher.dispatch(SearchSpotifyTracksTool.NAME, request, context);
        dispatcher.dispatch(SearchSpotifyTracksTool.NAME, request, context);
        dispatcher.dispatch(SearchSpotifyTracksTool.NAME, request, context);

        assertThatThrownBy(() -> dispatcher.dispatch(SearchSpotifyTracksTool.NAME, request, context))
                .isInstanceOf(AiServiceException.class)
                .hasMessageContaining("Maximum tool-call iterations");
    }

    private static final class RecordingTool implements AiTool {
        private final String name;
        private final Class<?> inputType;
        private Object lastArguments;
        private int invocations;

        private RecordingTool(String name, Class<?> inputType) {
            this.name = name;
            this.inputType = inputType;
        }

        @Override
        public String name() {
            return name;
        }

        @Override
        public String description() {
            return "test";
        }

        @Override
        public Class<?> inputType() {
            return inputType;
        }

        @Override
        public Object execute(Object arguments, AiToolExecutionContext context) {
            lastArguments = arguments;
            invocations++;
            return "ok";
        }
    }
}
