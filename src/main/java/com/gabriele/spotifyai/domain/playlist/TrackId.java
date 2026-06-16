package com.gabriele.spotifyai.domain.playlist;

/**
 * Strongly-typed identifier for a Spotify track.
 *
 * @param value the Spotify track URI or ID
 */
public record TrackId(String value) {

    /**
     * Creates a track identifier from a Spotify URI.
     *
     * @param spotifyUri the Spotify track URI (spotify:track:...)
     * @return a {@link TrackId}
     */
    public static TrackId fromSpotifyUri(String spotifyUri) {
        return new TrackId(spotifyUri);
    }
}
