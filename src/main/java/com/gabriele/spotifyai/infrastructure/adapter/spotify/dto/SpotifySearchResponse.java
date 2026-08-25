package com.gabriele.spotifyai.infrastructure.adapter.spotify.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.List;

/**
 * Response DTO for {@code GET /search} — {@code type=track} subset.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record SpotifySearchResponse(SpotifySearchTracksPage tracks) {

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record SpotifySearchTracksPage(List<SpotifyTrackObject> items) {}
}
