package com.gabriele.spotifyai.application.dto.result;

import lombok.Builder;

import java.util.List;

/**
 * Diagnostics for one track search: input, Spotify query, ranked candidates, and selection.
 */
@Builder
public record TrackSearchDiagnostic(
        String inputQuery,
        String spotifyQuery,
        List<TrackSummary> candidates,
        TrackSummary selected) {
}
