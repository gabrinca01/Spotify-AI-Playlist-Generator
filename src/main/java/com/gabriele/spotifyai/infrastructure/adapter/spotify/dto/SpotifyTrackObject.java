package com.gabriele.spotifyai.infrastructure.adapter.spotify.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;

/**
 * Track object from Spotify search results.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record SpotifyTrackObject(
        String id,
        String uri,
        String name,
        @JsonProperty("duration_ms") int durationMs,
        List<SpotifyArtistObject> artists,
        SpotifyAlbumObject album,
        Boolean explicit) {

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record SpotifyArtistObject(String id, String name) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record SpotifyAlbumObject(String name, @JsonProperty("release_date") String releaseDate) {}
}
