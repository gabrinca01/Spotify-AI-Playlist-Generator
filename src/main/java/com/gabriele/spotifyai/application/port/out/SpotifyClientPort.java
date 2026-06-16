package com.gabriele.spotifyai.application.port.out;

import com.gabriele.spotifyai.domain.playlist.Playlist;
import com.gabriele.spotifyai.domain.playlist.PlaylistIntent;
import com.gabriele.spotifyai.domain.playlist.Track;
import com.gabriele.spotifyai.domain.user.OAuthToken;

import java.util.List;

/**
 * Outbound port for Spotify Web API integration.
 *
 * <p>Implemented by Spotify adapter. Handles OAuth-authenticated
 * search, playlist creation, and track management.
 */
public interface SpotifyClientPort {

    /**
     * Searches Spotify for tracks matching the structured intent.
     *
     * @param intent the structured playlist intent
     * @param token  valid OAuth token
     * @return matching tracks
     */
    List<Track> searchTracks(PlaylistIntent intent, OAuthToken token);

    /**
     * Creates a playlist on Spotify and adds tracks.
     *
     * @param playlist the domain playlist to persist externally
     * @param token    valid OAuth token
     * @return the created playlist with Spotify metadata populated
     */
    Playlist createPlaylist(Playlist playlist, OAuthToken token);

    /**
     * Updates an existing Spotify playlist with new tracks.
     *
     * @param playlist the updated domain playlist
     * @param token    valid OAuth token
     * @return the updated playlist
     */
    Playlist updatePlaylist(Playlist playlist, OAuthToken token);

    /**
     * Refreshes an expired OAuth token.
     *
     * @param refreshToken the refresh token
     * @return a new valid OAuth token
     */
    OAuthToken refreshToken(String refreshToken);
}
