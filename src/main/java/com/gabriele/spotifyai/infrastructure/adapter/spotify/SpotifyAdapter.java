package com.gabriele.spotifyai.infrastructure.adapter.spotify;

import com.gabriele.spotifyai.application.dto.result.TrackSearchOutcome;
import com.gabriele.spotifyai.application.dto.result.UserPlaylistSummary;
import com.gabriele.spotifyai.application.port.out.SpotifyClientPort;
import com.gabriele.spotifyai.domain.playlist.Playlist;
import com.gabriele.spotifyai.domain.playlist.PlaylistIntent;
import com.gabriele.spotifyai.domain.playlist.Track;
import com.gabriele.spotifyai.domain.playlist.TrackSearchCriteria;
import com.gabriele.spotifyai.domain.user.OAuthToken;
import com.gabriele.spotifyai.infrastructure.monitoring.ApplicationMetrics;
import com.gabriele.spotifyai.infrastructure.security.SpotifyTokenRefreshService;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Spotify Web API adapter implementing {@link SpotifyClientPort}.
 *
 * <p>All paths from {@link SpotifyApiPaths} per OpenAPI schema.
 *
 * <p>Error handling:
 * <ul>
 *   <li>400 — fail immediately with Spotify {@code error.message}</li>
 *   <li>401 — refresh token once via {@link SpotifyTokenRefreshService}, then re-auth</li>
 *   <li>403 — scope/ownership failure, no retry</li>
 *   <li>429 — delegated to {@link SpotifyRateLimitInterceptor} (Retry-After)</li>
 *   <li>5xx — circuit breaker + limited retry</li>
 * </ul>
 *
 * <p>Playlist flow (non-deprecated endpoints):
 * <ol>
 *   <li>{@code POST /me/playlists} — create empty playlist</li>
 *   <li>{@code POST /playlists/{id}/items} — add tracks in batches of 100</li>
 * </ol>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SpotifyAdapter implements SpotifyClientPort {

    private final SpotifyTrackSearcher trackSearcher;
    private final SpotifyPlaylistCreator playlistCreator;
    private final SpotifyPlaylistItemService playlistItemService;
    private final SpotifyUserPlaylistService userPlaylistService;
    private final SpotifyTokenRefreshService tokenRefreshService;
    private final ApplicationMetrics applicationMetrics;

    @Override
    @CircuitBreaker(name = "spotify")
    public List<Track> searchTracks(PlaylistIntent intent, OAuthToken token) {
        log.debug("Searching Spotify tracks for intent: {}", intent.getTitle());
        // TODO: execute with token, on 401 refresh once and retry
        return trackSearcher.search(intent, token);
    }

    @Override
    @CircuitBreaker(name = "spotify")
    public List<Track> searchTracks(TrackSearchCriteria criteria, OAuthToken token) {
        log.info("Spotify catalog search: artist='{}' genre='{}' year={} limit={}",
                criteria.artist(), criteria.genre(), criteria.yearRange(), criteria.limit());
        return trackSearcher.search(criteria, token);
    }

    @Override
    @CircuitBreaker(name = "spotify")
    public TrackSearchOutcome searchTracksWithDiagnostics(String query, OAuthToken token) {
        return trackSearcher.searchWithDiagnostics(query, token);
    }

    @Override
    @CircuitBreaker(name = "spotify")
    public List<UserPlaylistSummary> listCurrentUserPlaylists(OAuthToken token) {
        return userPlaylistService.listCurrentUserPlaylists(token);
    }

    @Override
    @CircuitBreaker(name = "spotify")
    public Playlist createPlaylist(Playlist playlist, OAuthToken token) {
        log.info("Creating Spotify playlist: {}", playlist.getName());
        return playlistCreator.create(playlist, token);
    }

    @Override
    @CircuitBreaker(name = "spotify")
    public void addTracks(String playlistId, List<Track> tracks, OAuthToken token) {
        log.info("Adding {} track(s) to Spotify playlist id={}", tracks == null ? 0 : tracks.size(), playlistId);
        playlistItemService.addItems(playlistId, tracks, token);
    }

    @Override
    @CircuitBreaker(name = "spotify")
    public UserPlaylistSummary getPlaylist(String playlistId, OAuthToken token) {
        return userPlaylistService.getPlaylist(playlistId, token);
    }

    @Override
    @CircuitBreaker(name = "spotify")
    public Playlist updatePlaylist(Playlist playlist, OAuthToken token) {
        log.info("Updating Spotify playlist items: {}", playlist.getId());
        // TODO: PUT /playlists/{playlist_id}/items with uris — replaces all items
        return playlistItemService.replaceAllItems(playlist, token);
    }

    @Override
    public OAuthToken refreshToken(String refreshToken) {
        log.info("Refreshing Spotify OAuth token");
        return tokenRefreshService.refresh(refreshToken);
    }
}
