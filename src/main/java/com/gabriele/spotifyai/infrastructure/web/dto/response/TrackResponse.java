package com.gabriele.spotifyai.infrastructure.web.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;

/**
 * API response DTO for a track summary.
 */
@Builder
@Schema(description = "Track summary")
public record TrackResponse(
        @Schema(description = "Spotify track ID") String id,
        @Schema(description = "Track name") String name,
        @Schema(description = "Primary artist") String artist,
        @Schema(description = "Album name") String album,
        @Schema(description = "Duration in milliseconds") int durationMs) {
}
