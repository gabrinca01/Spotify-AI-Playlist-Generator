package com.gabriele.spotifyai.application.dto.tool;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * Untrusted LLM arguments for {@code search_spotify_tracks}.
 *
 * <p>Must not include user IDs, OAuth tokens, HTTP URLs, or Spotify API paths.
 * The application validates this payload before any Spotify call.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record TrackSearchToolRequest(
        String artist,
        String track,
        String album,
        String genre,
        String keywords,
        Integer yearFrom,
        Integer yearTo,
        Integer limit) {

    public TrackSearchToolRequest(
            String artist,
            String track,
            String album,
            String genre,
            Integer yearFrom,
            Integer yearTo,
            Integer limit) {
        this(artist, track, album, genre, null, yearFrom, yearTo, limit);
    }
}
