package com.gabriele.spotifyai.infrastructure.adapter.spotify;

import com.gabriele.spotifyai.application.port.out.SpotifyClientPort;
import com.gabriele.spotifyai.domain.playlist.Playlist;
import com.gabriele.spotifyai.domain.playlist.PlaylistIntent;
import com.gabriele.spotifyai.domain.playlist.Track;
import com.gabriele.spotifyai.domain.user.OAuthToken;
import com.gabriele.spotifyai.infrastructure.config.properties.SpotifyProperties;
import com.gabriele.spotifyai.infrastructure.monitoring.ApplicationMetrics;
import com.gabriele.spotifyai.shared.exception.SpotifyIntegrationException;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.util.List;

/**
 * Spotify Web API adapter implementing {@link SpotifyClientPort}.
 *
 * <p>Retry strategy:
 * <ul>
 *   <li>Transient errors (5xx, network) — retry with exponential backoff (max 3)</li>
 *   <li>Rate limit (429) — respect Retry-After header, wait + retry</li>
 *   <li>Auth errors (401) — attempt token refresh, retry once</li>
 *   <li>Client errors (4xx except 429) — fail immediately, no retry</li>
 * </ul>
 *
 * <p>Rate limit handling:
 * <ul>
 *   <li>Parse Retry-After header from 429 responses</li>
 *   <li>Apply configurable buffer ({@code app.spotify.rate-limit-buffer-ms})</li>
 *   <li>Record metric via {@link ApplicationMetrics#recordSpotifyRateLimit()}</li>
 *   <li>Circuit breaker opens after sustained failures</li>
 * </ul>
 *
 * <p>Playlist creation flow:
 * <ol>
 *   <li>POST /v1/users/{userId}/playlists — create empty playlist</li>
 *   <li>POST /v1/playlists/{id}/tracks — add tracks in batches of 100</li>
 *   <li>Return playlist with Spotify URL populated</li>
 * </ol>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SpotifyAdapter implements SpotifyClientPort {

    private final RestClient spotifyRestClient;
    private final SpotifyTrackSearcher trackSearcher;
    private final SpotifyPlaylistCreator playlistCreator;
    private final SpotifyProperties spotifyProperties;
    private final ApplicationMetrics applicationMetrics;

    @Override
    @CircuitBreaker(name = "spotify")
    @Retry(name = "spotify")
    public List<Track> searchTracks(PlaylistIntent intent, OAuthToken token) {
        log.debug("Searching Spotify tracks for intent: {}", intent.getTitle());
        // TODO: delegate to trackSearcher with authenticated client
        return trackSearcher.search(intent, token);
    }

    @Override
    @CircuitBreaker(name = "spotify")
    @Retry(name = "spotify")
    public Playlist createPlaylist(Playlist playlist, OAuthToken token) {
        log.info("Creating Spotify playlist: {}", playlist.getName());
        // TODO: delegate to playlistCreator
        return playlistCreator.create(playlist, token);
    }

    @Override
    @CircuitBreaker(name = "spotify")
    @Retry(name = "spotify")
    public Playlist updatePlaylist(Playlist playlist, OAuthToken token) {
        log.info("Updating Spotify playlist: {}", playlist.getId());
        // TODO: replace tracks via PUT /v1/playlists/{id}/tracks
        return null;
    }

    @Override
    public OAuthToken refreshToken(String refreshToken) {
        log.info("Refreshing Spotify OAuth token");
        // TODO: POST to https://accounts.spotify.com/api/token with refresh_token grant
        throw new SpotifyIntegrationException("Token refresh not yet implemented");
    }
}
