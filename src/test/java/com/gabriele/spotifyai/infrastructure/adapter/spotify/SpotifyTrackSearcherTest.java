package com.gabriele.spotifyai.infrastructure.adapter.spotify;

import com.gabriele.spotifyai.infrastructure.adapter.spotify.dto.SpotifyTrackObject;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.client.RestClient;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@ExtendWith(MockitoExtension.class)
@DisplayName("SpotifyTrackSearcher")
class SpotifyTrackSearcherTest {

    @Mock
    private RestClient spotifyRestClient;

    @Mock
    private SpotifyApiErrorHandler spotifyApiErrorHandler;

    @Mock
    private com.gabriele.spotifyai.infrastructure.adapter.spotify.mapper.SpotifyTrackMapper spotifyTrackMapper;

    private SpotifyTrackSearcher searcher;

    @BeforeEach
    void setUp() {
        searcher = new SpotifyTrackSearcher(spotifyRestClient, spotifyApiErrorHandler, spotifyTrackMapper);
    }

    @Test
    void normalizeTrackQuery_parsesTrackAndTwoWordArtist() {
        assertThat(searcher.normalizeTrackQuery("Bad Michael Jackson"))
                .isEqualTo("track:Bad artist:Michael Jackson");
    }

    @Test
    void normalizeTrackQuery_parsesMultiWordTrackAndTwoWordArtist() {
        assertThat(searcher.normalizeTrackQuery("Billie Jean Michael Jackson"))
                .isEqualTo("track:Billie Jean artist:Michael Jackson");
    }

    @Test
    void normalizeTrackQuery_passesThroughSpotifyFieldSyntax() {
        assertThat(searcher.normalizeTrackQuery("track:Thriller artist:Michael Jackson"))
                .isEqualTo("track:Thriller artist:Michael Jackson");
    }

    @Test
    void artistMatches_acceptsExactAndCollaborationCredits() {
        assertThat(searcher.artistMatches("Michael Jackson", "Michael Jackson")).isTrue();
        assertThat(searcher.artistMatches("Michael Jackson", "Michael Jackson feat. Justin Timberlake")).isTrue();
        assertThat(searcher.artistMatches("Queen", "Queen, David Bowie")).isTrue();
        assertThat(searcher.artistMatches("Simon & Garfunkel", "Simon & Garfunkel")).isTrue();
    }

    @Test
    void artistMatches_rejectsCoversAndTributes() {
        assertThat(searcher.artistMatches("Michael Jackson", "Michael Jackson Tribute Band")).isFalse();
        assertThat(searcher.artistMatches("Queen", "Queens of the Stone Age")).isFalse();
        assertThat(searcher.artistMatches("Queen", "The Queen Cover Project")).isFalse();
    }

    @Test
    void trackCreditsMatchArtist_checksAnyCreditedArtist() {
        SpotifyTrackObject underPressure = new SpotifyTrackObject(
                "id",
                "spotify:track:x",
                "Under Pressure",
                240000,
                List.of(
                        new SpotifyTrackObject.SpotifyArtistObject("queen-id", "Queen"),
                        new SpotifyTrackObject.SpotifyArtistObject("bowie-id", "David Bowie")),
                null,
                false);

        assertThat(searcher.trackCreditsMatchArtist("Queen", underPressure)).isTrue();
        assertThat(searcher.trackCreditsMatchArtist("David Bowie", underPressure)).isTrue();
        assertThat(searcher.trackCreditsMatchArtist("Michael Jackson", underPressure)).isFalse();
        assertThat(searcher.trackCreditsMatchArtistId("queen-id", underPressure)).isTrue();
        assertThat(searcher.trackCreditsMatchArtistId("mj-id", underPressure)).isFalse();
    }

    @Test
    void pagesNeededFor_scalesWithRequestedTrackCount() {
        assertThat(SpotifyTrackSearcher.pagesNeededFor(6)).isEqualTo(2);
        assertThat(SpotifyTrackSearcher.pagesNeededFor(10)).isEqualTo(2);
        assertThat(SpotifyTrackSearcher.pagesNeededFor(24)).isEqualTo(5);
        assertThat(SpotifyTrackSearcher.pagesNeededFor(30)).isEqualTo(6);
    }

    @Test
    void toSpotifyQuery_usesSemanticFieldFiltersNotUrls() {
        var criteria = new com.gabriele.spotifyai.domain.playlist.TrackSearchCriteria(
                "Radiohead",
                null,
                null,
                "rock",
                null,
                new com.gabriele.spotifyai.domain.shared.YearRange(1990, 1999),
                15);
        assertThat(searcher.toSpotifyQuery(criteria))
                .isEqualTo("artist:\"Radiohead\" genre:rock year:1990-1999");
    }
}
