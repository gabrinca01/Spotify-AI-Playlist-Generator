package com.gabriele.spotifyai.infrastructure.adapter.spotify;

import com.gabriele.spotifyai.domain.playlist.Playlist;
import com.gabriele.spotifyai.domain.user.OAuthToken;
import com.gabriele.spotifyai.shared.exception.SpotifyIntegrationException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/**
 * Creates playlists on Spotify and adds tracks in batches.
 *
 * <p>Spotify limits track additions to 100 per request.
 * This component handles batching automatically.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SpotifyPlaylistCreator {

    private static final int BATCH_SIZE = 100;

    private final RestClient spotifyRestClient;

    /**
     * Creates a playlist on Spotify and populates it with tracks.
     *
     * @param playlist the domain playlist
     * @param token    valid OAuth token
     * @return playlist with Spotify ID and URL populated
     */
    public Playlist create(Playlist playlist, OAuthToken token) {
        // TODO: POST /v1/me/playlists with name and description
        // TODO: batch add tracks via POST /v1/playlists/{id}/tracks
        // TODO: populate playlist.id and playlist.spotifyUrl
        throw new SpotifyIntegrationException("Playlist creation not yet implemented");
    }
}
