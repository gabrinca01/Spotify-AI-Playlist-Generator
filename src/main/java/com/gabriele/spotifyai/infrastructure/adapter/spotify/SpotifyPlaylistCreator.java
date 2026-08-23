package com.gabriele.spotifyai.infrastructure.adapter.spotify;

import com.gabriele.spotifyai.domain.playlist.Playlist;
import com.gabriele.spotifyai.domain.playlist.Track;
import com.gabriele.spotifyai.domain.user.OAuthToken;
import com.gabriele.spotifyai.shared.exception.SpotifyIntegrationException;
import com.gabriele.spotifyai.shared.config.FullApplicationOnly;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.util.List;
import java.util.Map;

/**
 * Creates playlists via OpenAPI endpoints.
 *
 * <ol>
 *   <li>{@code POST /me/playlists} — body: {@code name} (required), {@code description}, {@code public}</li>
 *   <li>{@code POST /playlists/{playlist_id}/items} — body: {@code uris[]} (max 100 per request)</li>
 * </ol>
 *
 * <p>Does not use deprecated {@code POST /users/{id}/playlists} or {@code /tracks} paths.
 */
@Slf4j
@FullApplicationOnly
@Component
@RequiredArgsConstructor
public class SpotifyPlaylistCreator {

    private static final int MAX_URIS_PER_REQUEST = 100;

    private final RestClient spotifyRestClient;

    /**
     * Creates a playlist on Spotify and populates it with tracks.
     *
     * @param playlist the domain playlist
     * @param token    valid OAuth token
     * @return playlist with Spotify ID and external URL populated
     */
    public Playlist create(Playlist playlist, OAuthToken token) {
        // TODO: POST SpotifyApiPaths.CREATE_PLAYLIST with Authorization Bearer
        // Body: { "name": "...", "description": "...", "public": false }
        // Response: PlaylistObject — extract id, external_urls.spotify

        // TODO: batch POST SpotifyApiPaths.playlistItems(playlistId)
        // Body: { "uris": ["spotify:track:...", ...] } — max 100 per request

        throw new SpotifyIntegrationException("Playlist creation not yet implemented");
    }

    private void addItemsInBatches(String playlistId, List<Track> tracks, OAuthToken token) {
        // TODO: partition tracks into batches of MAX_URIS_PER_REQUEST
        // POST /playlists/{playlist_id}/items for each batch
    }

    /**
     * Request body for {@code POST /me/playlists} per OpenAPI schema.
     */
    private record CreatePlaylistRequest(String name, String description, boolean isPublic) {
        Map<String, Object> toBody() {
            return Map.of(
                    "name", name,
                    "description", description != null ? description : "",
                    "public", isPublic);
        }
    }
}
