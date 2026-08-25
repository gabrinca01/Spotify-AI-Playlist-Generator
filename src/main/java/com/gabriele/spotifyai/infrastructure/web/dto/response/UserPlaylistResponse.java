package com.gabriele.spotifyai.infrastructure.web.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;

/**
 * Summary of a user-owned Spotify playlist.
 */
@Builder
@Schema(description = "User playlist summary")
public record UserPlaylistResponse(
        @Schema(description = "Spotify playlist ID") String id,
        @Schema(description = "Playlist name") String name,
        @Schema(description = "Spotify playlist URL") String spotifyUrl,
        @Schema(description = "Current track count") int trackCount) {
}
