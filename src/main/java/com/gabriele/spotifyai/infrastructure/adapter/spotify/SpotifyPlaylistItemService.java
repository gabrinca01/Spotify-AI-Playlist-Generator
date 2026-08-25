package com.gabriele.spotifyai.infrastructure.adapter.spotify;

import com.gabriele.spotifyai.domain.playlist.Playlist;
import com.gabriele.spotifyai.domain.playlist.Track;
import com.gabriele.spotifyai.domain.user.OAuthToken;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import java.util.List;
import java.util.Map;

/**
 * Manages playlist items via non-deprecated {@code /playlists/{id}/items} endpoints.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SpotifyPlaylistItemService {

    private static final int MAX_URIS_PER_REQUEST = 100;

    private final RestClient spotifyRestClient;
    private final SpotifyApiErrorHandler spotifyApiErrorHandler;

    /**
     * Appends tracks to an existing playlist via {@code POST /playlists/{id}/items}.
     */
    public void addItems(String playlistId, List<Track> tracks, OAuthToken token) {
        if (tracks == null || tracks.isEmpty()) {
            return;
        }

        List<String> uris = tracks.stream()
                .map(track -> toSpotifyUri(track.getId().value()))
                .toList();

        log.info("Adding {} track(s) to Spotify playlist id={}", uris.size(), playlistId);

        try {
            for (int offset = 0; offset < uris.size(); offset += MAX_URIS_PER_REQUEST) {
                List<String> batch = uris.subList(offset, Math.min(offset + MAX_URIS_PER_REQUEST, uris.size()));
                log.info("POST playlist items batch: playlistId={} uris={}", playlistId, batch);
                spotifyRestClient.post()
                        .uri(SpotifyApiPaths.playlistItems(playlistId))
                        .headers(headers -> headers.setBearerAuth(token.accessToken()))
                        .body(Map.of("uris", batch))
                        .retrieve()
                        .toBodilessEntity();
            }
            log.info("Added {} track(s) to Spotify playlist id={}", uris.size(), playlistId);
        } catch (RestClientResponseException ex) {
            throw spotifyApiErrorHandler.handle(ex);
        }
    }

    /**
     * Replaces all playlist items via {@code PUT /playlists/{playlist_id}/items}.
     */
    public Playlist replaceAllItems(Playlist playlist, OAuthToken token) {
        // TODO: PUT SpotifyApiPaths.playlistItems(playlist.getId().value())
        return playlist;
    }

    /**
     * Loads current playlist items for conversational refinement context.
     */
    public List<Track> getItems(String playlistId, OAuthToken token) {
        // TODO: GET SpotifyApiPaths.playlistItems(playlistId) with pagination
        return List.of();
    }

    /**
     * Removes items via {@code DELETE /playlists/{playlist_id}/items}.
     */
    public void removeItems(String playlistId, List<String> trackUris, OAuthToken token) {
        // TODO: DELETE with body { "items": [{ "uri": "..." }, ...] }
    }

    private String toSpotifyUri(String trackIdOrUri) {
        if (trackIdOrUri.startsWith("spotify:")) {
            return trackIdOrUri;
        }
        return "spotify:track:" + trackIdOrUri;
    }
}
