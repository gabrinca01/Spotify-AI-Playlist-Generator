package com.gabriele.spotifyai.application.port.out;

import com.gabriele.spotifyai.application.dto.result.TrackSearchOutcome;
import com.gabriele.spotifyai.application.dto.result.UserPlaylistSummary;
import com.gabriele.spotifyai.domain.playlist.Playlist;
import com.gabriele.spotifyai.domain.playlist.PlaylistIntent;
import com.gabriele.spotifyai.domain.playlist.Track;
import com.gabriele.spotifyai.domain.playlist.TrackSearchCriteria;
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
     * Searches the Spotify catalog using semantic filters (never a raw URL).
     *
     * @param criteria artist / track / album / genre / year / limit
     * @param token    valid OAuth token for the authenticated user
     * @return matching tracks (may be empty)
     */
    List<Track> searchTracks(TrackSearchCriteria criteria, OAuthToken token);

    /**
     * Free-text track search with ranked candidates (manual UI / add-tracks flow).
     *
     * @param query free-text query such as {@code "Billie Jean Michael Jackson"}
     * @param token valid OAuth token
     * @return selected track plus candidates for diagnostics
     */
    TrackSearchOutcome searchTracksWithDiagnostics(String query, OAuthToken token);

    /**
     * Lists playlists accessible to the authenticated Spotify user.
     *
     * @param token valid OAuth token
     * @return playlist summaries (may be empty)
     */
    List<UserPlaylistSummary> listCurrentUserPlaylists(OAuthToken token);

    /**
     * Creates a playlist on Spotify and adds tracks.
     *
     * @param playlist the domain playlist to persist externally
     * @param token    valid OAuth token
     * @return the created playlist with Spotify metadata populated
     */
    Playlist createPlaylist(Playlist playlist, OAuthToken token);

    /**
     * Appends tracks to an existing playlist owned/accessible by the token's user.
     *
     * @param playlistId Spotify playlist id (not a URL)
     * @param tracks     tracks to append
     * @param token      valid OAuth token
     */
    void addTracks(String playlistId, List<Track> tracks, OAuthToken token);

    /**
     * Loads playlist metadata if the authenticated user can access it.
     *
     * @param playlistId Spotify playlist id
     * @param token      valid OAuth token
     * @return playlist summary
     */
    UserPlaylistSummary getPlaylist(String playlistId, OAuthToken token);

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
