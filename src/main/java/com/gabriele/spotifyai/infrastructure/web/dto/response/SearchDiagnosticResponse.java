package com.gabriele.spotifyai.infrastructure.web.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;

import java.util.List;

/**
 * API response for one track search, including ranked Spotify candidates.
 */
@Builder
@Schema(description = "Search diagnostic for a track query")
public record SearchDiagnosticResponse(
        @Schema(description = "Original user query") String inputQuery,
        @Schema(description = "Normalized Spotify search query") String spotifyQuery,
        @Schema(description = "Ranked candidates from Spotify") List<TrackResponse> candidates,
        @Schema(description = "Selected track") TrackResponse selected) {
}
