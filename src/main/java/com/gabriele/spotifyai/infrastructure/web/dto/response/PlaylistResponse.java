package com.gabriele.spotifyai.infrastructure.web.dto.response;

import com.gabriele.spotifyai.domain.generation.GenerationStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;

import java.time.Instant;
import java.util.List;

/**
 * API response DTO for playlist generation results.
 */
@Builder
@Schema(description = "Playlist generation result")
public record PlaylistResponse(
        @Schema(description = "Generation request ID") String requestId,
        @Schema(description = "Spotify playlist ID") String playlistId,
        @Schema(description = "Playlist name") String playlistName,
        @Schema(description = "Spotify playlist URL") String playlistUrl,
        @Schema(description = "Number of tracks") int trackCount,
        @Schema(description = "Generation status") GenerationStatus status,
        @Schema(description = "Track summaries") List<TrackResponse> tracks,
        @Schema(description = "Search diagnostics for each query") List<SearchDiagnosticResponse> searchDiagnostics,
        @Schema(description = "Title extracted by the AI") String extractedTitle,
        @Schema(description = "Artists extracted by the AI") List<String> extractedArtists,
        @Schema(description = "Requested track count extracted by the AI") Integer requestedTrackCount,
        @Schema(description = "Structured intent extracted for this request") ExtractedIntentSummaryResponse extractedIntent,
        @Schema(description = "Completion timestamp") Instant completedAt) {
}
