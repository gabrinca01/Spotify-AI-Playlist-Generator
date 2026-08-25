package com.gabriele.spotifyai.infrastructure.adapter.spotify.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.Map;

/**
 * Response DTO for {@code POST /me/playlists}.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record SpotifyPlaylistObject(
        String id,
        String name,
        @JsonProperty("external_urls") Map<String, String> externalUrls) {}
