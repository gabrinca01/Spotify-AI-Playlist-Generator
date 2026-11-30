package com.gabriele.spotifyai.application.dto.tool;

import java.util.List;

/**
 * Structured result of {@code search_spotify_tracks} for the LLM and orchestrator.
 */
public record TrackSearchToolResult(
        String querySummary,
        int matchCount,
        List<ToolTrackView> tracks) {

    public static TrackSearchToolResult empty(String querySummary) {
        return new TrackSearchToolResult(querySummary, 0, List.of());
    }
}
