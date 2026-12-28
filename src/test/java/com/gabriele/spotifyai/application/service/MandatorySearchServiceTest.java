package com.gabriele.spotifyai.application.service;

import com.gabriele.spotifyai.application.port.out.SpotifyClientPort;
import com.gabriele.spotifyai.application.search.SearchExecutionResult;
import com.gabriele.spotifyai.application.search.SearchExecutionSettings;
import com.gabriele.spotifyai.domain.playlist.PlaylistIntent;
import com.gabriele.spotifyai.domain.playlist.Track;
import com.gabriele.spotifyai.domain.playlist.TrackId;
import com.gabriele.spotifyai.domain.playlist.TrackSearchCriteria;
import com.gabriele.spotifyai.domain.service.PlaylistCompositionService;
import com.gabriele.spotifyai.domain.shared.YearRange;
import com.gabriele.spotifyai.domain.user.OAuthToken;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeast;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class MandatorySearchServiceTest {

    @Mock
    private SpotifyClientPort spotifyClientPort;

    private MandatorySearchService service;
    private OAuthToken token;

    @BeforeEach
    void setUp() {
        service = new MandatorySearchService(
                spotifyClientPort,
                new PlaylistCompositionService(),
                SearchExecutionSettings.defaults());
        token = new OAuthToken("access", "refresh", Instant.now().plusSeconds(60), "Bearer");
    }

    @Test
    void shouldExecuteItalianAndInternationalDiscoveryAndIgnoreInventedArtists() {
        PlaylistIntent intent = nostalgicIntent();
        when(spotifyClientPort.searchTracks(any(TrackSearchCriteria.class), eq(token)))
                .thenReturn(List.of(track("spotify:track:aaaaaaaaaaaaaaaaaaaaaa", "Song", "Artist")));

        SearchExecutionResult result = service.execute(intent, token, "corr-eros");

        ArgumentCaptor<TrackSearchCriteria> captor = ArgumentCaptor.forClass(TrackSearchCriteria.class);
        verify(spotifyClientPort, atLeast(2)).searchTracks(captor.capture(), eq(token));
        assertThat(captor.getAllValues()).noneMatch(criteria ->
                criteria.artist() != null && criteria.artist().equalsIgnoreCase("Eros Ramazzotti"));
        assertThat(captor.getAllValues()).anyMatch(criteria ->
                criteria.keywords() != null && criteria.keywords().toLowerCase().contains("italian"));
        assertThat(captor.getAllValues()).anyMatch(criteria ->
                criteria.keywords() != null && criteria.keywords().toLowerCase().contains("international"));
        assertThat(result.coverage().mandatorySearchComplete()).isTrue();
    }

    @Test
    void shouldDeduplicateOverlappingSearchHits() {
        PlaylistIntent intent = PlaylistIntent.builder()
                .title("Two artists")
                .requiredArtists(List.of("Radiohead", "Massive Attack"))
                .maxTracks(2)
                .build();
        Track shared = track("spotify:track:aaaaaaaaaaaaaaaaaaaaaa", "Shared", "Radiohead");
        when(spotifyClientPort.searchTracks(any(TrackSearchCriteria.class), eq(token)))
                .thenReturn(List.of(shared));

        SearchExecutionResult result = service.execute(intent, token, "corr-dup");

        assertThat(result.candidateTracks()).hasSize(1);
        assertThat(result.coverage().uniqueCandidates()).isEqualTo(1);
        assertThat(result.diagnostics()).hasSize(2);
    }

    @Test
    void shouldAttemptBoundedExpansionWhenMandatoryHitsAreInsufficient() {
        PlaylistIntent intent = PlaylistIntent.builder()
                .title("Queen mix")
                .artists(List.of("Queen"))
                .moods(List.of("epic"))
                .maxTracks(4)
                .exactTrackCount(true)
                .build();
        Track queen = track("spotify:track:aaaaaaaaaaaaaaaaaaaaaa", "Bohemian Rhapsody", "Queen");
        Track extra = track("spotify:track:bbbbbbbbbbbbbbbbbbbbbb", "Epic Song", "Other");
        when(spotifyClientPort.searchTracks(any(TrackSearchCriteria.class), eq(token)))
                .thenAnswer(invocation -> {
                    TrackSearchCriteria criteria = invocation.getArgument(0);
                    if (criteria.hasArtist()) {
                        return List.of(queen);
                    }
                    return List.of(extra);
                });

        SearchExecutionResult result = service.execute(intent, token, "corr-expand");

        assertThat(result.coverage().executedMandatorySearches()).isEqualTo(1);
        assertThat(result.coverage().executedExpansionSearches()).isGreaterThanOrEqualTo(1);
        assertThat(result.candidateTracks()).extracting(Track::getName)
                .contains("Bohemian Rhapsody", "Epic Song");
    }

    private static PlaylistIntent nostalgicIntent() {
        return PlaylistIntent.builder()
                .title("Nostalgic Italian & International 2000s")
                .concept("nostalgic")
                .moods(List.of("nostalgic"))
                .languages(List.of("Italian", "English"))
                .excludedVersions(List.of("remix"))
                .yearRange(new YearRange(2000, 2009))
                .maxTracks(10)
                .originalPrompt("Create a nostalgic playlist with Italian and international music from the 2000s, avoiding remixes.")
                .build();
    }

    private static Track track(String uri, String name, String artist) {
        return Track.builder()
                .id(TrackId.fromSpotifyUri(uri))
                .name(name)
                .artist(artist)
                .durationMs(200000)
                .releaseYear(2004)
                .build();
    }
}
