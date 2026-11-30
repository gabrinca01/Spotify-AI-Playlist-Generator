package com.gabriele.spotifyai.domain.playlist;

import java.util.regex.Pattern;

/**
 * Strongly-typed identifier for a Spotify track.
 *
 * @param value the Spotify track URI ({@code spotify:track:...})
 */
public record TrackId(String value) {

    private static final Pattern SPOTIFY_TRACK_ID = Pattern.compile("^[A-Za-z0-9]{22}$");
    private static final String URI_PREFIX = "spotify:track:";

    /**
     * Creates a track identifier from a Spotify URI.
     *
     * @param spotifyUri the Spotify track URI (spotify:track:...)
     * @return a {@link TrackId}
     */
    public static TrackId fromSpotifyUri(String spotifyUri) {
        return new TrackId(spotifyUri);
    }

    /**
     * Parses an untrusted LLM/user string into a Spotify track URI.
     *
     * <p>Accepts a 22-character Spotify id or {@code spotify:track:{id}}. Rejects URLs and paths.
     */
    public static TrackId parseUntrusted(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new IllegalArgumentException("Track id is required");
        }
        String trimmed = raw.trim();
        String lower = trimmed.toLowerCase();
        if (lower.contains("://") || lower.contains("/v1/") || lower.contains("api.spotify.com")) {
            throw new IllegalArgumentException("Track id must not be a URL or API path");
        }
        String id;
        if (trimmed.startsWith(URI_PREFIX)) {
            id = trimmed.substring(URI_PREFIX.length());
        } else if (trimmed.startsWith("spotify:")) {
            throw new IllegalArgumentException("Only spotify:track: URIs are supported");
        } else {
            id = trimmed;
        }
        if (!SPOTIFY_TRACK_ID.matcher(id).matches()) {
            throw new IllegalArgumentException("Track id is not a valid Spotify track identifier");
        }
        return fromSpotifyUri(URI_PREFIX + id);
    }
}
