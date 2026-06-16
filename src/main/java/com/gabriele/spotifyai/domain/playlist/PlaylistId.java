package com.gabriele.spotifyai.domain.playlist;

/**
 * Strongly-typed identifier for the {@link Playlist} aggregate.
 *
 * @param value the Spotify playlist ID or internal domain ID
 */
public record PlaylistId(String value) {

    /**
     * Creates a playlist identifier from Spotify's external ID.
     *
     * @param spotifyPlaylistId the Spotify playlist ID
     * @return a {@link PlaylistId}
     */
    public static PlaylistId fromSpotifyId(String spotifyPlaylistId) {
        return new PlaylistId(spotifyPlaylistId);
    }
}
