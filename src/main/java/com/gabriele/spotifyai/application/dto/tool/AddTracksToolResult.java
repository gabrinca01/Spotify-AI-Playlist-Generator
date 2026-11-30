package com.gabriele.spotifyai.application.dto.tool;

/**
 * Compact result of {@code add_tracks_to_playlist}.
 */
public record AddTracksToolResult(
        String playlistId,
        int addedTrackCount,
        int skippedDuplicateCount) {
}
