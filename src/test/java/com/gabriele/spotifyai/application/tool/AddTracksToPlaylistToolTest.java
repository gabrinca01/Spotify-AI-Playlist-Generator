package com.gabriele.spotifyai.application.tool;

import com.gabriele.spotifyai.application.dto.result.UserPlaylistSummary;
import com.gabriele.spotifyai.application.dto.tool.AddTracksToolRequest;
import com.gabriele.spotifyai.application.dto.tool.AddTracksToolResult;
import com.gabriele.spotifyai.application.port.out.SpotifyClientPort;
import com.gabriele.spotifyai.domain.playlist.Playlist;
import com.gabriele.spotifyai.domain.playlist.PlaylistId;
import com.gabriele.spotifyai.domain.playlist.Track;
import com.gabriele.spotifyai.domain.playlist.TrackId;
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
import java.util.List;
import java.util.stream.IntStream;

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
@DisplayName("AddTracksToPlaylistTool")
class AddTracksToPlaylistToolTest {

    static final String TRACK_A = "4uLU6hMCjMI75M1A2tKUQC";
    static final String TRACK_B = "7ouMYWpwJ422jRcDASZB7P";
    static final String TRACK_FOREIGN = "11dFghVXANMlKmJYs3CQ8X";
    static final String PLAYLIST_ID = "plCreated";

    @Mock
    private SpotifyClientPort spotifyClientPort;

    private AddTracksToPlaylistTool tool;
    private UserId ownerId;
    private AiToolExecutionContext context;

    @BeforeEach
    void setUp() {
        tool = new AddTracksToPlaylistTool(spotifyClientPort);
        ownerId = UserId.generate();
        context = new AiToolExecutionContext(
                new OAuthToken("access", "refresh", Instant.now().plusSeconds(3600), "Bearer"),
                ownerId,
                "corr-add",
                6);
        context.rememberCreatedPlaylist(Playlist.builder()
                .id(PlaylistId.fromSpotifyId(PLAYLIST_ID))
                .ownerId(ownerId)
                .name("Best 80s Rock")
                .tracks(new ArrayList<>())
                .createdAt(Instant.now())
                .build());
        context.recordTracks(List.of(track(TRACK_A, "Song A"), track(TRACK_B, "Song B")));
    }

    @Test
    void shouldAddSelectedTracksToCreatedPlaylist() {
        when(spotifyClientPort.getPlaylist(eq(PLAYLIST_ID), eq(context.token())))
                .thenReturn(UserPlaylistSummary.builder()
                        .id(PLAYLIST_ID)
                        .name("Best 80s Rock")
                        .trackCount(0)
                        .build());

        AddTracksToolResult result = (AddTracksToolResult) tool.execute(
                new AddTracksToolRequest(PLAYLIST_ID, List.of(TRACK_A, "spotify:track:" + TRACK_B)),
                context);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<Track>> captor = ArgumentCaptor.forClass(List.class);
        verify(spotifyClientPort).addTracks(eq(PLAYLIST_ID), captor.capture(), eq(context.token()));
        assertThat(captor.getValue()).hasSize(2);
        assertThat(result.playlistId()).isEqualTo(PLAYLIST_ID);
        assertThat(result.addedTrackCount()).isEqualTo(2);
        assertThat(result.skippedDuplicateCount()).isZero();
    }

    @Test
    void shouldRejectTrackIdsNotReturnedBySearchInThisSession() {
        assertThatThrownBy(() -> tool.execute(
                new AddTracksToolRequest(PLAYLIST_ID, List.of(TRACK_FOREIGN)), context))
                .isInstanceOf(ValidationException.class)
                .hasMessageContaining("not among candidates");
        verify(spotifyClientPort, never()).addTracks(any(), anyList(), any());
    }

    @Test
    void shouldRejectEmptyTrackList() {
        assertThatThrownBy(() -> tool.execute(new AddTracksToolRequest(PLAYLIST_ID, List.of()), context))
                .isInstanceOf(ValidationException.class)
                .hasMessageContaining("track id");
        verify(spotifyClientPort, never()).addTracks(any(), anyList(), any());
    }

    @Test
    void shouldRejectInvalidTrackIds() {
        assertThatThrownBy(() -> tool.execute(
                new AddTracksToolRequest(PLAYLIST_ID, List.of("https://open.spotify.com/track/" + TRACK_A)),
                context))
                .isInstanceOf(ValidationException.class)
                .hasMessageContaining("URL");
    }

    @Test
    void shouldSkipDuplicateTrackIdsInTheSameInvocation() {
        when(spotifyClientPort.getPlaylist(eq(PLAYLIST_ID), eq(context.token())))
                .thenReturn(UserPlaylistSummary.builder().id(PLAYLIST_ID).name("Best 80s Rock").trackCount(0).build());

        AddTracksToolResult result = (AddTracksToolResult) tool.execute(
                new AddTracksToolRequest(PLAYLIST_ID, List.of(TRACK_A, TRACK_A, "spotify:track:" + TRACK_A)),
                context);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<Track>> captor = ArgumentCaptor.forClass(List.class);
        verify(spotifyClientPort).addTracks(eq(PLAYLIST_ID), captor.capture(), eq(context.token()));
        assertThat(captor.getValue()).hasSize(1);
        assertThat(result.addedTrackCount()).isEqualTo(1);
        assertThat(result.skippedDuplicateCount()).isEqualTo(2);
    }

    @Test
    void shouldRejectExcessiveNumberOfTracks() {
        List<String> tooMany = IntStream.range(0, AddTracksToPlaylistTool.MAX_TRACKS_PER_INVOCATION + 1)
                .mapToObj(i -> TRACK_A)
                .toList();

        assertThatThrownBy(() -> tool.execute(new AddTracksToolRequest(PLAYLIST_ID, tooMany), context))
                .isInstanceOf(ValidationException.class)
                .hasMessageContaining("At most");
        verify(spotifyClientPort, never()).addTracks(any(), anyList(), any());
    }

    @Test
    void shouldRejectAddingTracksToUnauthorizedPlaylist() {
        assertThatThrownBy(() -> tool.execute(
                new AddTracksToolRequest("someone-elses-playlist", List.of(TRACK_A)), context))
                .isInstanceOf(UnauthorizedException.class)
                .hasMessageContaining("not accessible");
        verify(spotifyClientPort, never()).getPlaylist(any(), any());
        verify(spotifyClientPort, never()).addTracks(any(), anyList(), any());
    }

    @Test
    void shouldRejectAddingTracksBeforePlaylistIsCreated() {
        AiToolExecutionContext empty = new AiToolExecutionContext(
                new OAuthToken("access", "refresh", Instant.now().plusSeconds(3600), "Bearer"),
                ownerId,
                "corr-before",
                6);
        empty.recordTracks(List.of(track(TRACK_A, "Song A")));

        assertThatThrownBy(() -> tool.execute(
                new AddTracksToolRequest(PLAYLIST_ID, List.of(TRACK_A)), empty))
                .isInstanceOf(ValidationException.class)
                .hasMessageContaining("must be created");
    }

    @Test
    void shouldSkipTracksAlreadyAddedInThisSession() {
        when(spotifyClientPort.getPlaylist(eq(PLAYLIST_ID), eq(context.token())))
                .thenReturn(UserPlaylistSummary.builder().id(PLAYLIST_ID).name("Best 80s Rock").trackCount(0).build());

        tool.execute(new AddTracksToolRequest(PLAYLIST_ID, List.of(TRACK_A)), context);
        AddTracksToolResult second = (AddTracksToolResult) tool.execute(
                new AddTracksToolRequest(PLAYLIST_ID, List.of(TRACK_A)), context);

        assertThat(second.addedTrackCount()).isZero();
        assertThat(second.skippedDuplicateCount()).isEqualTo(1);
        verify(spotifyClientPort, times(1)).addTracks(eq(PLAYLIST_ID), anyList(), eq(context.token()));
    }

    @Test
    void shouldPropagateSpotifyFailureWhenAddingTracks() {
        when(spotifyClientPort.getPlaylist(eq(PLAYLIST_ID), eq(context.token())))
                .thenReturn(UserPlaylistSummary.builder().id(PLAYLIST_ID).name("Best 80s Rock").trackCount(0).build());
        org.mockito.Mockito.doThrow(new SpotifyApiException(429, "Rate limited"))
                .when(spotifyClientPort).addTracks(eq(PLAYLIST_ID), anyList(), eq(context.token()));

        assertThatThrownBy(() -> tool.execute(
                new AddTracksToolRequest(PLAYLIST_ID, List.of(TRACK_A)), context))
                .isInstanceOf(SpotifyApiException.class)
                .hasMessageContaining("Rate limited");
    }

    private static Track track(String id, String name) {
        return Track.builder()
                .id(TrackId.fromSpotifyUri("spotify:track:" + id))
                .name(name)
                .artist("Artist")
                .durationMs(200_000)
                .build();
    }
}
