package com.gabriele.spotifyai.application.tool;

import com.gabriele.spotifyai.application.dto.tool.TrackSearchToolRequest;
import com.gabriele.spotifyai.application.dto.tool.TrackSearchToolResult;
import com.gabriele.spotifyai.application.port.out.SpotifyClientPort;
import com.gabriele.spotifyai.domain.playlist.Track;
import com.gabriele.spotifyai.domain.playlist.TrackId;
import com.gabriele.spotifyai.domain.playlist.TrackSearchCriteria;
import com.gabriele.spotifyai.domain.user.OAuthToken;
import com.gabriele.spotifyai.shared.exception.ValidationException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("SearchSpotifyTracksTool")
class SearchSpotifyTracksToolTest {

    @Mock
    private SpotifyClientPort spotifyClientPort;

    private SearchSpotifyTracksTool tool;
    private AiToolExecutionContext context;

    @BeforeEach
    void setUp() {
        tool = new SearchSpotifyTracksTool(spotifyClientPort);
        context = new AiToolExecutionContext(
                new OAuthToken("access", "refresh", Instant.now().plusSeconds(3600), "Bearer"),
                "corr-search",
                6);
    }

    @Test
    void shouldSearchTracksUsingAiProvidedFilters() {
        Track track = Track.builder()
                .id(TrackId.fromSpotifyUri("spotify:track:okc"))
                .name("Karma Police")
                .artist("Radiohead")
                .album("OK Computer")
                .durationMs(264000)
                .releaseYear(1997)
                .build();
        when(spotifyClientPort.searchTracks(any(TrackSearchCriteria.class), eq(context.token())))
                .thenReturn(List.of(track));

        TrackSearchToolResult result = (TrackSearchToolResult) tool.execute(
                new TrackSearchToolRequest("Radiohead", null, null, null, 1990, 1999, 15),
                context);

        ArgumentCaptor<TrackSearchCriteria> captor = ArgumentCaptor.forClass(TrackSearchCriteria.class);
        verify(spotifyClientPort).searchTracks(captor.capture(), eq(context.token()));
        assertThat(captor.getValue().artist()).isEqualTo("Radiohead");
        assertThat(captor.getValue().yearRange().startYear()).isEqualTo(1990);
        assertThat(captor.getValue().yearRange().endYear()).isEqualTo(1999);
        assertThat(captor.getValue().limit()).isEqualTo(15);
        assertThat(result.matchCount()).isEqualTo(1);
        assertThat(result.tracks().getFirst().name()).isEqualTo("Karma Police");
        assertThat(context.collectedTracks()).hasSize(1);
    }

    @Test
    void shouldRejectInvalidTrackLimitByValidationOnUrl() {
        assertThatThrownBy(() -> tool.execute(
                new TrackSearchToolRequest("https://api.spotify.com/v1/search", null, null, null, null, null, 10),
                context))
                .isInstanceOf(ValidationException.class)
                .hasMessageContaining("URL");
    }

    @Test
    void shouldUseAuthenticatedSpotifyUserTokenNotAiSuppliedIdentity() {
        when(spotifyClientPort.searchTracks(any(TrackSearchCriteria.class), eq(context.token())))
                .thenReturn(List.of());

        tool.execute(new TrackSearchToolRequest("Queen", null, null, null, null, null, 5), context);

        verify(spotifyClientPort).searchTracks(any(TrackSearchCriteria.class), eq(context.token()));
        assertThat(context.token().accessToken()).isEqualTo("access");
    }

    @Test
    void shouldRejectInvalidYearRange() {
        assertThatThrownBy(() -> tool.execute(
                new TrackSearchToolRequest("Queen", null, null, null, 1999, 1990, 5),
                context))
                .isInstanceOf(ValidationException.class)
                .hasMessageContaining("Year range");
    }
}
