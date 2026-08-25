package com.gabriele.spotifyai.infrastructure.adapter.spotify.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;
import java.util.Map;

/**
 * Response DTO for {@code GET /me/playlists}.
 *
 * <p>Spotify now exposes the item count under {@code items.total}; {@code tracks} is deprecated.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record SpotifyUserPlaylistsResponse(List<SpotifyPlaylistSummaryObject> items) {

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record SpotifyPlaylistSummaryObject(
            String id,
            String name,
            @JsonProperty("external_urls") Map<String, String> externalUrls,
            /** Preferred field — total playlist items (tracks/episodes). */
            PlaylistCountRef items,
            /** Deprecated by Spotify; kept as fallback. */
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
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record PlaylistCountRef(String href, int total) {}
}
