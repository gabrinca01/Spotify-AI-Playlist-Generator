package com.gabriele.spotifyai.infrastructure.adapter.spotify;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.gabriele.spotifyai.application.dto.result.UserPlaylistSummary;
import com.gabriele.spotifyai.domain.playlist.Playlist;
import com.gabriele.spotifyai.domain.playlist.Track;
import com.gabriele.spotifyai.domain.playlist.TrackId;
import com.gabriele.spotifyai.domain.user.OAuthToken;
import com.gabriele.spotifyai.domain.user.UserId;
import com.gabriele.spotifyai.infrastructure.adapter.spotify.mapper.SpotifyTrackMapper;
import com.gabriele.spotifyai.infrastructure.config.properties.SpotifyProperties;
import com.gabriele.spotifyai.infrastructure.monitoring.ApplicationMetrics;
import com.gabriele.spotifyai.shared.exception.ResourceNotFoundException;
import com.gabriele.spotifyai.shared.exception.SpotifyApiException;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

import java.io.IOException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Deterministic Spotify HTTP adapter tests using MockWebServer.
 *
 * <p>Never calls the real Spotify API.
 */
@DisplayName("Spotify playlist HTTP (MockWebServer)")
class SpotifyPlaylistHttpIntegrationTest {

    private MockWebServer server;
    private OAuthToken token;
    private SpotifyPlaylistCreator playlistCreator;
    private SpotifyPlaylistItemService playlistItemService;
    private SpotifyUserPlaylistService userPlaylistService;
    private SpotifyApiErrorHandler errorHandler;

    @BeforeEach
    void setUp() throws IOException {
        server = new MockWebServer();
        server.start();
        token = new OAuthToken("test-access-token", "refresh", Instant.now().plusSeconds(3600), "Bearer");
        errorHandler = new SpotifyApiErrorHandler(new ObjectMapper());
        RestClient client = RestClient.builder().baseUrl(server.url("/").toString().replaceAll("/$", "")).build();
        playlistItemService = new SpotifyPlaylistItemService(client, errorHandler);
        playlistCreator = new SpotifyPlaylistCreator(client, errorHandler, playlistItemService);
        userPlaylistService = new SpotifyUserPlaylistService(client, errorHandler);
    }

    @AfterEach
    void tearDown() throws IOException {
        server.shutdown();
    }

    @Test
    void shouldCreateEmptyPlaylistWithBearerAuth() throws Exception {
        server.enqueue(new MockResponse()
                .setResponseCode(201)
                .setHeader("Content-Type", "application/json")
                .setBody("""
                        {"id":"pl1","name":"Best 80s Rock","external_urls":{"spotify":"https://open.spotify.com/playlist/pl1"}}
                        """));

        Playlist created = playlistCreator.create(Playlist.builder()
                .ownerId(UserId.generate())
                .name("Best 80s Rock")
                .description("desc")
                .tracks(new ArrayList<>())
                .createdAt(Instant.now())
                .build(), token);

        assertThat(created.getId().value()).isEqualTo("pl1");
        assertThat(created.getSpotifyUrl()).contains("pl1");

        RecordedRequest request = server.takeRequest(1, TimeUnit.SECONDS);
        assertThat(request.getMethod()).isEqualTo("POST");
        assertThat(request.getPath()).isEqualTo("/me/playlists");
        assertThat(request.getHeader("Authorization")).isEqualTo("Bearer test-access-token");
        assertThat(request.getBody().readUtf8()).contains("Best 80s Rock");
    }

    @Test
    void shouldAddTracksToPlaylist() throws Exception {
        server.enqueue(new MockResponse().setResponseCode(201));

        playlistItemService.addItems("pl1", List.of(track("4uLU6hMCjMI75M1A2tKUQC")), token);

        RecordedRequest request = server.takeRequest(1, TimeUnit.SECONDS);
        assertThat(request.getMethod()).isEqualTo("POST");
        assertThat(request.getPath()).isEqualTo("/playlists/pl1/items");
        assertThat(request.getHeader("Authorization")).isEqualTo("Bearer test-access-token");
        assertThat(request.getBody().readUtf8()).contains("spotify:track:4uLU6hMCjMI75M1A2tKUQC");
    }

    @Test
    void shouldGetPlaylistSummary() throws Exception {
        server.enqueue(new MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody("""
                        {"id":"pl1","name":"Best 80s Rock","external_urls":{"spotify":"https://open.spotify.com/playlist/pl1"},"items":{"total":12}}
                        """));

        UserPlaylistSummary summary = userPlaylistService.getPlaylist("pl1", token);

        assertThat(summary.id()).isEqualTo("pl1");
        assertThat(summary.trackCount()).isEqualTo(12);

        RecordedRequest request = server.takeRequest(1, TimeUnit.SECONDS);
        assertThat(request.getMethod()).isEqualTo("GET");
        assertThat(request.getPath()).isEqualTo("/playlists/pl1");
        assertThat(request.getHeader("Authorization")).isEqualTo("Bearer test-access-token");
    }

    @Test
    void shouldMap401ToSpotifyApiException() {
        server.enqueue(new MockResponse()
                .setResponseCode(401)
                .setHeader("Content-Type", "application/json")
                .setBody("""
                        {"error":{"status":401,"message":"The access token expired"}}
                        """));

        assertThatThrownBy(() -> userPlaylistService.getPlaylist("pl1", token))
                .isInstanceOf(SpotifyApiException.class)
                .satisfies(ex -> {
                    SpotifyApiException spotify = (SpotifyApiException) ex;
                    assertThat(spotify.getHttpStatus()).isEqualTo(401);
                    assertThat(spotify.getSpotifyMessage()).contains("expired");
                    assertThat(spotify.isReauthRequired()).isTrue();
                });
    }

    @Test
    void shouldMap403ToSpotifyApiException() {
        server.enqueue(new MockResponse()
                .setResponseCode(403)
                .setHeader("Content-Type", "application/json")
                .setBody("""
                        {"error":{"status":403,"message":"Insufficient client scope"}}
                        """));

        assertThatThrownBy(() -> playlistItemService.addItems(
                "pl1", List.of(track("4uLU6hMCjMI75M1A2tKUQC")), token))
                .isInstanceOf(SpotifyApiException.class)
                .satisfies(ex -> assertThat(((SpotifyApiException) ex).getHttpStatus()).isEqualTo(403));
    }

    @Test
    void shouldMap404ToResourceNotFound() {
        server.enqueue(new MockResponse().setResponseCode(404));

        assertThatThrownBy(() -> userPlaylistService.getPlaylist("missing", token))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void shouldMapMalformedCreateResponse() {
        server.enqueue(new MockResponse()
                .setResponseCode(201)
                .setHeader("Content-Type", "application/json")
                .setBody("{}"));

        assertThatThrownBy(() -> playlistCreator.create(Playlist.builder()
                .ownerId(UserId.generate())
                .name("Broken")
                .tracks(new ArrayList<>())
                .createdAt(Instant.now())
                .build(), token))
                .isInstanceOf(com.gabriele.spotifyai.shared.exception.SpotifyIntegrationException.class);
    }

    @Test
    void shouldSearchTracksViaAdapterPort() throws Exception {
        server.enqueue(new MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody("""
                        {"tracks":{"items":[{"id":"4uLU6hMCjMI75M1A2tKUQC","name":"Song","uri":"spotify:track:4uLU6hMCjMI75M1A2tKUQC","duration_ms":200000,"artists":[{"name":"Artist"}],"album":{"name":"Album"}}]}}
                        """));

        RestClient client = RestClient.builder().baseUrl(server.url("/").toString().replaceAll("/$", "")).build();
        SpotifyTrackSearcher searcher = new SpotifyTrackSearcher(client, errorHandler, new SpotifyTrackMapper());
        var outcome = searcher.searchWithDiagnostics("Song Artist", token);

        assertThat(outcome.selected().getId().value()).contains("4uLU6hMCjMI75M1A2tKUQC");
        RecordedRequest request = server.takeRequest(1, TimeUnit.SECONDS);
        assertThat(request.getMethod()).isEqualTo("GET");
        assertThat(request.getPath()).startsWith("/search");
        assertThat(request.getHeader("Authorization")).isEqualTo("Bearer test-access-token");
    }

    @Test
    void shouldSurface429AfterRetriesExhausted() {
        SpotifyProperties properties = new SpotifyProperties();
        properties.setMaxRetries(0);
        properties.setRetryBackoffMs(1);
        properties.setRateLimitBufferMs(0);
        ApplicationMetrics metrics = new ApplicationMetrics(new SimpleMeterRegistry());
        SpotifyRateLimitInterceptor interceptor = new SpotifyRateLimitInterceptor(properties, metrics);
        RestClient client = RestClient.builder()
                .baseUrl(server.url("/").toString().replaceAll("/$", ""))
                .requestInterceptor(interceptor)
                .build();
        SpotifyUserPlaylistService limited = new SpotifyUserPlaylistService(client, errorHandler);

        server.enqueue(new MockResponse().setResponseCode(429).setHeader("Retry-After", "0"));

        assertThatThrownBy(() -> limited.getPlaylist("pl1", token))
                .isInstanceOf(SpotifyApiException.class)
                .satisfies(ex -> assertThat(((SpotifyApiException) ex).getHttpStatus()).isEqualTo(429));
    }

    private static Track track(String id) {
        return Track.builder()
                .id(TrackId.fromSpotifyUri("spotify:track:" + id))
                .name("Song")
                .artist("Artist")
                .durationMs(200_000)
                .build();
    }
}
