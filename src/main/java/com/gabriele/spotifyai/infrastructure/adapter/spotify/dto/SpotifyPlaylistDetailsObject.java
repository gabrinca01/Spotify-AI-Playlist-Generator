package com.gabriele.spotifyai.infrastructure.adapter.spotify.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.Map;

/**
 * Response DTO for {@code GET /playlists/{id}} (summary fields only).
 *
 * <p>Spotify now exposes the item count under {@code items.total}; {@code tracks} is deprecated.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record SpotifyPlaylistDetailsObject(
        String id,
        String name,
        @JsonProperty("external_urls") Map<String, String> externalUrls,
        PlaylistCountRef items,
        PlaylistCountRef tracks) {

    /**
     * Resolves the playlist size, preferring the non-deprecated {@code items} field.
     */
    public int resolveTrackCount() {
        if (items != null) {
            return items.total();
        }
        if (tracks != null) {
            return tracks.total();
        }
        return 0;
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record PlaylistCountRef(String href, int total) {}
}
