package com.gabriele.spotifyai.infrastructure.web.dto.response;

import com.gabriele.spotifyai.domain.generation.GenerationStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;

import java.time.Instant;

/**
 * API response DTO for a generation history entry.
 */
@Builder
@Schema(description = "Generation history entry")
public record HistoryEntryResponse(
        @Schema(description = "Request ID") String requestId,
        @Schema(description = "Prompt summary") String promptSummary,
        @Schema(description = "Status") GenerationStatus status,
        @Schema(description = "Playlist ID") String playlistId,
        @Schema(description = "Playlist name") String playlistName,
        @Schema(description = "Track count") int trackCount,
        @Schema(description = "Created at") Instant createdAt,
        @Schema(description = "Completed at") Instant completedAt) {
}
