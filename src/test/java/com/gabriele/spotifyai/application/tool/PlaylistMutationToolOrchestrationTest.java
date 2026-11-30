package com.gabriele.spotifyai.application.tool;

import com.gabriele.spotifyai.application.dto.result.UserPlaylistSummary;
import com.gabriele.spotifyai.application.dto.tool.AddTracksToolRequest;
import com.gabriele.spotifyai.application.dto.tool.AddTracksToolResult;
import com.gabriele.spotifyai.application.dto.tool.CreatePlaylistToolRequest;
import com.gabriele.spotifyai.application.dto.tool.CreatePlaylistToolResult;
import com.gabriele.spotifyai.application.dto.tool.TrackSearchToolRequest;
import com.gabriele.spotifyai.application.dto.tool.TrackSearchToolResult;
import com.gabriele.spotifyai.application.port.out.SpotifyClientPort;
import com.gabriele.spotifyai.domain.playlist.Playlist;
import com.gabriele.spotifyai.domain.playlist.PlaylistId;
import com.gabriele.spotifyai.domain.playlist.Track;
import com.gabriele.spotifyai.domain.playlist.TrackId;
import com.gabriele.spotifyai.domain.playlist.TrackSearchCriteria;
import com.gabriele.spotifyai.domain.user.OAuthToken;
import com.gabriele.spotifyai.domain.user.UserId;
import com.gabriele.spotifyai.shared.exception.AiServiceException;
import com.gabriele.spotifyai.shared.exception.SpotifyApiException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.stubbing.Answer;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("playlist tool orchestration")
class PlaylistMutationToolOrchestrationTest {

    static final String TRACK_A = "4uLU6hMCjMI75M1A2tKUQC";
    static final String TRACK_B = "7ouMYWpwJ422jRcDASZB7P";
    static final String PLAYLIST_ID = "plCreated";

    @Mock
    private SpotifyClientPort spotifyClientPort;

    private AiToolDispatcher dispatcher;
    private AiToolExecutionContext context;
    private UserId ownerId;

    @BeforeEach
    void setUp() {
        dispatcher = new AiToolDispatcher(List.of(
                new SearchSpotifyTracksTool(spotifyClientPort),
                new CreateSpotifyPlaylistTool(spotifyClientPort),
                new AddTracksToPlaylistTool(spotifyClientPort)));
        ownerId = UserId.generate();
        context = new AiToolExecutionContext(
                new OAuthToken("access", "refresh", Instant.now().plusSeconds(3600), "Bearer"),
                ownerId,
                "corr-orch",
                6);
    }

    @Test
    void shouldSearchThenCreateThenAdd() {
        stubSearchAndCreate();
        when(spotifyClientPort.getPlaylist(eq(PLAYLIST_ID), any()))
                .thenReturn(UserPlaylistSummary.builder().id(PLAYLIST_ID).name("Best 80s Rock").trackCount(0).build());

        TrackSearchToolResult search = (TrackSearchToolResult) dispatcher.dispatch(
                SearchSpotifyTracksTool.NAME,
                new TrackSearchToolRequest(null, null, null, "rock", 1980, 1989, 30),
                context);
        CreatePlaylistToolResult created = (CreatePlaylistToolResult) dispatcher.dispatch(
                CreateSpotifyPlaylistTool.NAME,
                new CreatePlaylistToolRequest("Best 80s Rock", "20 classic rock tracks"),
                context);
        AddTracksToolResult added = (AddTracksToolResult) dispatcher.dispatch(
                AddTracksToPlaylistTool.NAME,
                new AddTracksToolRequest(created.playlistId(), List.of(TRACK_A, TRACK_B)),
                context);

        assertThat(search.matchCount()).isEqualTo(2);
        assertThat(created.playlistId()).isEqualTo(PLAYLIST_ID);
        assertThat(added.addedTrackCount()).isEqualTo(2);
        assertThat(context.createdPlaylist().getTracks()).hasSize(2);
        verify(spotifyClientPort).createPlaylist(any(Playlist.class), any());
        verify(spotifyClientPort).addTracks(eq(PLAYLIST_ID), anyList(), any());
    }

    @Test
    void shouldAllowMultipleSearchesBeforeCreateAndAdd() {
        stubSearchAndCreate();
        when(spotifyClientPort.getPlaylist(eq(PLAYLIST_ID), any()))
                .thenReturn(UserPlaylistSummary.builder().id(PLAYLIST_ID).name("Best 80s Rock").trackCount(0).build());

        dispatcher.dispatch(
                SearchSpotifyTracksTool.NAME,
                new TrackSearchToolRequest("Queen", null, null, null, 1980, 1989, 10),
                context);
        dispatcher.dispatch(
                SearchSpotifyTracksTool.NAME,
                new TrackSearchToolRequest(null, null, null, "rock", 1980, 1989, 10),
                context);
        dispatcher.dispatch(
                CreateSpotifyPlaylistTool.NAME,
                new CreatePlaylistToolRequest("Best 80s Rock", null),
                context);
        AddTracksToolResult added = (AddTracksToolResult) dispatcher.dispatch(
                AddTracksToPlaylistTool.NAME,
                new AddTracksToolRequest(PLAYLIST_ID, List.of(TRACK_A)),
                context);

        assertThat(context.collectedTracks()).hasSize(4);
        assertThat(added.addedTrackCount()).isEqualTo(1);
        verify(spotifyClientPort, times(2)).searchTracks(any(TrackSearchCriteria.class), any());
    }

    @Test
    void shouldSurfaceCreateFailureWithoutAddingTracks() {
        when(spotifyClientPort.searchTracks(any(TrackSearchCriteria.class), any())).thenReturn(List.of(track(TRACK_A)));
        when(spotifyClientPort.createPlaylist(any(Playlist.class), any()))
                .thenThrow(new SpotifyApiException(500, "Could not create playlist"));

        dispatcher.dispatch(
                SearchSpotifyTracksTool.NAME,
                new TrackSearchToolRequest(null, null, null, "rock", 1980, 1989, 10),
                context);

        assertThatThrownBy(() -> dispatcher.dispatch(
                CreateSpotifyPlaylistTool.NAME,
                new CreatePlaylistToolRequest("Best 80s Rock", null),
                context))
                .isInstanceOf(SpotifyApiException.class)
                .hasMessageContaining("Could not create playlist");
        verify(spotifyClientPort, never()).addTracks(any(), anyList(), any());
        assertThat(context.createdPlaylist()).isNull();
    }

    @Test
    void shouldSurfaceAddFailureAfterSuccessfulCreate() {
        stubSearchAndCreate();
        when(spotifyClientPort.getPlaylist(eq(PLAYLIST_ID), any()))
                .thenReturn(UserPlaylistSummary.builder().id(PLAYLIST_ID).name("Best 80s Rock").trackCount(0).build());
        org.mockito.Mockito.doThrow(new SpotifyApiException(403, "Insufficient client scope"))
                .when(spotifyClientPort).addTracks(eq(PLAYLIST_ID), anyList(), any());

        dispatcher.dispatch(
                SearchSpotifyTracksTool.NAME,
                new TrackSearchToolRequest(null, null, null, "rock", 1980, 1989, 10),
                context);
        dispatcher.dispatch(
                CreateSpotifyPlaylistTool.NAME,
                new CreatePlaylistToolRequest("Best 80s Rock", null),
                context);

        assertThatThrownBy(() -> dispatcher.dispatch(
                AddTracksToPlaylistTool.NAME,
                new AddTracksToolRequest(PLAYLIST_ID, List.of(TRACK_A)),
                context))
                .isInstanceOf(SpotifyApiException.class)
                .hasMessageContaining("scope");
    }

    @Test
    void shouldStopAfterMaximumToolIterations() {
        AiToolExecutionContext tight = new AiToolExecutionContext(
                new OAuthToken("access", "refresh", Instant.now().plusSeconds(3600), "Bearer"),
                ownerId,
                "corr-max",
                2);
        when(spotifyClientPort.searchTracks(any(TrackSearchCriteria.class), any())).thenReturn(List.of(track(TRACK_A)));

        dispatcher.dispatch(
                SearchSpotifyTracksTool.NAME,
                new TrackSearchToolRequest("Queen", null, null, null, null, null, 5),
                tight);
        dispatcher.dispatch(
                SearchSpotifyTracksTool.NAME,
                new TrackSearchToolRequest("Queen", null, null, null, null, null, 5),
                tight);

        assertThatThrownBy(() -> dispatcher.dispatch(
                SearchSpotifyTracksTool.NAME,
                new TrackSearchToolRequest("Queen", null, null, null, null, null, 5),
                tight))
                .isInstanceOf(AiServiceException.class)
                .hasMessageContaining("Maximum tool-call iterations");
    }

    private void stubSearchAndCreate() {
        when(spotifyClientPort.searchTracks(any(TrackSearchCriteria.class), any()))
                .thenReturn(List.of(track(TRACK_A), track(TRACK_B)));
        when(spotifyClientPort.createPlaylist(any(Playlist.class), any())).thenAnswer((Answer<Playlist>) invocation -> {
            Playlist requested = invocation.getArgument(0);
            return Playlist.builder()
                    .id(PlaylistId.fromSpotifyId(PLAYLIST_ID))
                    .ownerId(requested.getOwnerId())
                    .name(requested.getName())
                    .description(requested.getDescription())
                    .spotifyUrl("https://open.spotify.com/playlist/" + PLAYLIST_ID)
                    .tracks(new ArrayList<>())
                    .createdAt(Instant.now())
                    .build();
        });
    }

    private static Track track(String id) {
        return Track.builder()
                .id(TrackId.fromSpotifyUri("spotify:track:" + id))
                .name("Song " + id.substring(0, 4))
                .artist("Artist")
                .durationMs(200_000)
                .releaseYear(1985)
                .build();
    }
}
