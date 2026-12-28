package com.gabriele.spotifyai.application.search;

/**
 * Intent dimension that a search step is meant to cover.
 *
 * <p>Coverage means the application attempted the search. It does not mean
 * Spotify metadata verified language, genre, mood, or version.
 */
public enum SearchDimension {
    REQUIRED_TRACK,
    REQUIRED_ARTIST,
    PREFERRED_ARTIST,
    ALBUM,
    INSPIRATION_TRACK,
    INSPIRATION_ARTIST,
    GENRE,
    LANGUAGE,
    INTERNATIONAL,
    BROAD_DISCOVERY
}
