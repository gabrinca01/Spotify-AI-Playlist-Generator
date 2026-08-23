package com.gabriele.spotifyai.infrastructure.adapter.spotify;

import com.gabriele.spotifyai.domain.playlist.Playlist;
import com.gabriele.spotifyai.domain.playlist.Track;
import com.gabriele.spotifyai.domain.user.OAuthToken;
import com.gabriele.spotifyai.shared.config.FullApplicationOnly;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.util.List;
import java.util.Map;

/**
 * Manages playlist items via non-deprecated {@code /playlists/{id}/items} endpoints.
 *
 * <ul>
 *   <li>{@code GET} — load items for refinement context</li>
 *   <li>{@code PUT} — replace all items ({@code uris} in body)</li>
 *   <li>{@code DELETE} — remove specific items</li>
 * </ul>
 */
@Slf4j
@FullApplicationOnly
@Component
@RequiredArgsConstructor
public class SpotifyPlaylistItemService {

    private static final int MAX_URIS_PER_REQUEST = 100;

    private final RestClient spotifyRestClient;

    /**
     * Replaces all playlist items via {@code PUT /playlists/{playlist_id}/items}.
     *
     * @param playlist updated playlist with track list
     * @param token    valid OAuth token
     * @return playlist unchanged except Spotify-confirmed state
     */
    public Playlist replaceAllItems(Playlist playlist, OAuthToken token) {
        // TODO: PUT SpotifyApiPaths.playlistItems(playlist.getId().value())
        // Body: { "uris": ["spotify:track:...", ...] } — max 100; batch if needed
        return playlist;
    }

    /**
     * Loads current playlist items for conversational refinement context.
     *
     * @param playlistId Spotify playlist ID
     * @param token      valid OAuth token
     * @return track summaries (minimal fields — do not cache beyond request scope)
     */
    public List<Track> getItems(String playlistId, OAuthToken token) {
        // TODO: GET SpotifyApiPaths.playlistItems(playlistId) with pagination
        // Requires scope: playlist-read-private
        return List.of();
    }

    /**
     * Removes items via {@code DELETE /playlists/{playlist_id}/items}.
     */
    public void removeItems(String playlistId, List<String> trackUris, OAuthToken token) {
        // TODO: DELETE with body { "items": [{ "uri": "..." }, ...] }
    }
}
