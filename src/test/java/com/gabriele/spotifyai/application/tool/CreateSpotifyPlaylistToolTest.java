package com.gabriele.spotifyai.application.tool;

import com.gabriele.spotifyai.application.dto.tool.CreatePlaylistToolRequest;
import com.gabriele.spotifyai.application.dto.tool.CreatePlaylistToolResult;
import com.gabriele.spotifyai.application.port.out.SpotifyClientPort;
import com.gabriele.spotifyai.domain.playlist.Playlist;
import com.gabriele.spotifyai.domain.playlist.PlaylistId;
import com.gabriele.spotifyai.domain.user.OAuthToken;
import com.gabriele.spotifyai.domain.user.UserId;
import com.gabriele.spotifyai.shared.exception.SpotifyApiException;
import com.gabriele.spotifyai.shared.exception.UnauthorizedException;
import com.gabriele.spotifyai.shared.exception.ValidationException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.ArrayList;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("CreateSpotifyPlaylistTool")
class CreateSpotifyPlaylistToolTest {

    @Mock
    private SpotifyClientPort spotifyClientPort;

    private CreateSpotifyPlaylistTool tool;
    private UserId ownerId;
    private AiToolExecutionContext context;

    @BeforeEach
    void setUp() {
        tool = new CreateSpotifyPlaylistTool(spotifyClientPort);
        ownerId = UserId.generate();
        context = new AiToolExecutionContext(
                new OAuthToken("access", "refresh", Instant.now().plusSeconds(3600), "Bearer"),
                ownerId,
                "corr-create",
                6);
    }

    @Test
    void shouldCreatePlaylistForAuthenticatedUser() {
        Playlist created = Playlist.builder()
                .id(PlaylistId.fromSpotifyId("plCreated"))
                .ownerId(ownerId)
                .name("Best 80s Rock")
                .spotifyUrl("https://open.spotify.com/playlist/plCreated")
                .tracks(new ArrayList<>())
                .createdAt(Instant.now())
                .build();
        when(spotifyClientPort.createPlaylist(any(Playlist.class), eq(context.token()))).thenReturn(created);

        CreatePlaylistToolResult result = (CreatePlaylistToolResult) tool.execute(
                new CreatePlaylistToolRequest("Best 80s Rock", "20 classic rock tracks"),
                context);

        ArgumentCaptor<Playlist> captor = ArgumentCaptor.forClass(Playlist.class);
        verify(spotifyClientPort).createPlaylist(captor.capture(), eq(context.token()));
        assertThat(captor.getValue().getOwnerId()).isEqualTo(ownerId);
        assertThat(captor.getValue().getName()).isEqualTo("Best 80s Rock");
        assertThat(captor.getValue().getTracks()).isEmpty();
        assertThat(result.playlistId()).isEqualTo("plCreated");
        assertThat(result.playlistUrl()).contains("plCreated");
        assertThat(result.name()).isEqualTo("Best 80s Rock");
        assertThat(context.createdPlaylist().getId().value()).isEqualTo("plCreated");
    }

    @Test
    void shouldRejectPlaylistCreationWithEmptyName() {
        assertThatThrownBy(() -> tool.execute(new CreatePlaylistToolRequest("  ", "desc"), context))
                .isInstanceOf(ValidationException.class)
                .hasMessageContaining("name");
    }

    @Test
    void shouldRejectPlaylistCreationWithInvalidNameLength() {
        String tooLong = "x".repeat(CreateSpotifyPlaylistTool.MAX_NAME_LENGTH + 1);

        assertThatThrownBy(() -> tool.execute(new CreatePlaylistToolRequest(tooLong, null), context))
                .isInstanceOf(ValidationException.class)
                .hasMessageContaining("name");
    }

    @Test
    void shouldRejectPlaylistCreationWithoutAuthenticatedUser() {
        AiToolExecutionContext anonymous = new AiToolExecutionContext(
                new OAuthToken("access", "refresh", Instant.now().plusSeconds(3600), "Bearer"),
                "corr-anon",
                6);

        assertThatThrownBy(() -> tool.execute(
                new CreatePlaylistToolRequest("Best 80s Rock", null), anonymous))
                .isInstanceOf(UnauthorizedException.class)
                .hasMessageContaining("Authenticated user");
    }

    @Test
    void shouldPropagateSpotifyFailureWhenCreatingPlaylist() {
        when(spotifyClientPort.createPlaylist(any(Playlist.class), eq(context.token())))
                .thenThrow(new SpotifyApiException(500, "Spotify is unavailable"));

        assertThatThrownBy(() -> tool.execute(
                new CreatePlaylistToolRequest("Best 80s Rock", null), context))
                .isInstanceOf(SpotifyApiException.class)
                .hasMessageContaining("unavailable");
    }
}
