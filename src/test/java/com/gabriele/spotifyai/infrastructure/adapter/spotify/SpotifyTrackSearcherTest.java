package com.gabriele.spotifyai.infrastructure.adapter.spotify;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.client.RestClient;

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
}
