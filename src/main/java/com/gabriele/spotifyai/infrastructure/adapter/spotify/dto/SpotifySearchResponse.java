package com.gabriele.spotifyai.infrastructure.adapter.spotify.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.List;

/**
 * Response DTO for {@code GET /search}.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record SpotifySearchResponse(
        SpotifySearchTracksPage tracks,
        SpotifySearchArtistsPage artists) {

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record SpotifySearchTracksPage(List<SpotifyTrackObject> items) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record SpotifySearchArtistsPage(List<SpotifyArtistObject> items) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record SpotifyArtistObject(String id, String name) {}
}
